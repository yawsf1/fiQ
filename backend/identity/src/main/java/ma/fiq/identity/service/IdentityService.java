package ma.fiq.identity.service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import ma.fiq.common.error.ApiException;
import ma.fiq.common.error.ErrorCode;
import ma.fiq.common.events.Events;
import ma.fiq.common.events.Outbox;
import ma.fiq.common.security.Hashes;
import ma.fiq.common.web.PageResult;
import ma.fiq.identity.model.Dto;
import ma.fiq.identity.model.User;
import ma.fiq.identity.repository.LinkedAccountRepository;
import ma.fiq.identity.repository.SecurityEventRepository;
import ma.fiq.identity.repository.TokenRepository;
import ma.fiq.identity.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class IdentityService {
    private static final int MAX_ATTEMPTS = 5;
    private static final Duration LOCK = Duration.ofMinutes(15);

    private final UserRepository users;
    private final PasswordEncoder passwords;
    private final LinkedAccountRepository linkedAccounts;
    private final SecurityEventRepository securityEvents;
    private final TokenRepository tokens;
    private final Outbox outbox;
    private final StringRedisTemplate redis;
    private final String appUrl;
    private final String decoyHash;

    public IdentityService(UserRepository users, PasswordEncoder passwords, LinkedAccountRepository linkedAccounts, SecurityEventRepository securityEvents, TokenRepository tokens, Outbox outbox, StringRedisTemplate redis, @Value("${fiq.app-url}") String appUrl) {
        this.users = users;
        this.passwords = passwords;
        this.linkedAccounts = linkedAccounts;
        this.securityEvents = securityEvents;
        this.tokens = tokens;
        this.outbox = outbox;
        this.redis = redis;
        this.appUrl = appUrl;
        this.decoyHash = passwords.encode(Hashes.randomToken());
    }

    private static String email(String raw) {
        return raw.strip().toLowerCase(Locale.ROOT);
    }

    /** Never reveals whether the address exists: an existing owner gets an email instead. */
    @Transactional
    public void register(Dto.RegisterRequest r) {
        checkPassword(r.password(), r.email(), "password");
        String hash = passwords.encode(r.password());
        var existing = users.findByEmail(email(r.email()));
        if (existing.isPresent()) {
            if (existing.get().isEmailVerified()) mail(existing.get(), "account-exists", "/login");
            else sendVerification(existing.get());
            return;
        }
        User u = new User();
        u.setEmail(email(r.email()));
        u.setName(r.name().strip());
        u.setLanguage(r.language());
        u.setPasswordHash(hash);
        users.saveAndFlush(u);
        outbox.publish(Events.USER_REGISTERED, new Events.UserRegistered(u.getId(), u.getEmail(), u.getName(), u.getLanguage()));
        sendVerification(u);
    }

    @Transactional
    public void resendVerification(String address) {
        users.findByEmail(email(address)).filter(u -> !u.isEmailVerified()).ifPresent(this::sendVerification);
    }

    private void sendVerification(User u) {
        mail(u, "verify-email", "/verify-email?token=" + issue(u, "VERIFY_EMAIL", Duration.ofHours(24)));
    }

    @Transactional
    public void verifyEmail(String token) {
        User u = consume(token, "VERIFY_EMAIL");
        u.setEmailVerified(true);
        event(u.getId(), "EMAIL_VERIFIED", null, null);
    }

    @Transactional
    public void forgot(String address) {
        users.findByEmail(email(address)).filter(u -> u.getStatus().equals("ACTIVE"))
            .ifPresent(u -> mail(u, "reset-password", "/reset-password?token=" + issue(u, "RESET_PASSWORD", Duration.ofMinutes(30))));
    }

    @Transactional
    public void reset(Dto.ResetPasswordRequest r) {
        User u = consume(r.token(), "RESET_PASSWORD");
        checkPassword(r.password(), u.getEmail(), "password");
        u.setPasswordHash(passwords.encode(r.password()));
        u.setEmailVerified(true); // control of the mailbox was just proven
        u.setFailedAttempts(0);
        u.setLockedUntil(null);
        event(u.getId(), "PASSWORD_RESET", null, null);
        revokeSessions(u.getId());
    }

    @Transactional
    public void changePassword(UUID userId, Dto.ChangePasswordRequest r) {
        User u = users.findById(userId).orElseThrow(ApiException::notFound);
        if (u.getPasswordHash() == null || !passwords.matches(r.currentPassword(), u.getPasswordHash())) {
            throw ApiException.field("currentPassword", "INCORRECT", "validation.incorrectPassword", Map.of());
        }
        checkPassword(r.newPassword(), u.getEmail(), "newPassword");
        u.setPasswordHash(passwords.encode(r.newPassword()));
        event(userId, "PASSWORD_CHANGED", null, null);
        revokeSessions(userId);
        mail(u, "password-changed", "/settings");
    }

    @Transactional(noRollbackFor = ApiException.class)
    public Dto.Principal login(Dto.InternalLogin r) {
        User u = users.lockByEmail(email(r.email())).orElse(null);
        if (u == null || u.getPasswordHash() == null) {
            passwords.matches(r.password(), decoyHash); // equalise timing for unknown addresses
            throw new ApiException(ErrorCode.INVALID_CREDENTIALS);
        }
        if (u.getLockedUntil() != null && u.getLockedUntil().isAfter(Instant.now())) throw new ApiException(ErrorCode.ACCOUNT_LOCKED);
        if (!passwords.matches(r.password(), u.getPasswordHash())) {
            u.setFailedAttempts(u.getFailedAttempts() + 1);
            if (u.getFailedAttempts() >= MAX_ATTEMPTS) {
                u.setLockedUntil(Instant.now().plus(LOCK));
                u.setFailedAttempts(0);
                event(u.getId(), "ACCOUNT_LOCKED", r.ip(), r.agent());
            } else {
                event(u.getId(), "LOGIN_FAILED", r.ip(), r.agent());
            }
            throw new ApiException(ErrorCode.INVALID_CREDENTIALS);
        }
        requireUsable(u);
        u.setFailedAttempts(0);
        u.setLockedUntil(null);
        event(u.getId(), "LOGIN", r.ip(), r.agent());
        return principal(u);
    }

    private static final Map<String, String> GUEST = Map.of("en", "Visitor", "fr", "Visiteur", "ar", "زائر", "ary", "ضيف");

    /**
     * An account of its own for somebody who only wants to try the demonstration. It starts with no password and an address
     * nobody can receive mail at, so it lives exactly as long as the session that opened it. The gateway decides whether guests are welcome.
     */
    @Transactional
    public Dto.Principal guest(Dto.InternalGuest r) {
        String id = UUID.randomUUID().toString();
        User u = new User();
        u.setEmail("guest-" + id + "@guest.fiq.test");
        u.setName(GUEST.get(r.language()) + " " + id.substring(0, 4));
        u.setLanguage(r.language());
        u.setEmailVerified(true);
        users.saveAndFlush(u);
        outbox.publish(Events.USER_REGISTERED, new Events.UserRegistered(u.getId(), u.getEmail(), u.getName(), u.getLanguage()));
        event(u.getId(), "LOGIN", r.ip(), r.agent());
        return principal(u);
    }

    /** Links by provider subject first, then by an email the provider has verified. */
    @Transactional
    public Dto.Principal oauth(Dto.InternalOAuth r) {
        UUID linked = linkedAccounts.find(r.provider(), r.subject()).orElse(null);
        User u;
        if (linked != null) {
            u = users.findById(linked).orElseThrow(ApiException::notFound);
        } else {
            if (!r.emailVerified()) throw new ApiException(ErrorCode.EMAIL_NOT_VERIFIED);
            u = users.findByEmail(email(r.email())).orElse(null);
            if (u == null) {
                u = new User();
                u.setEmail(email(r.email()));
                u.setName(r.name() == null || r.name().isBlank() ? r.email().split("@")[0] : r.name());
                u.setEmailVerified(true);
                users.saveAndFlush(u);
                outbox.publish(Events.USER_REGISTERED, new Events.UserRegistered(u.getId(), u.getEmail(), u.getName(), u.getLanguage()));
            } else if (!u.isEmailVerified()) {
                u.setPasswordHash(null); // whoever pre-registered this address never proved they own it
                u.setEmailVerified(true);
            }
            linkedAccounts.link(r.provider(), r.subject(), u.getId());
        }
        requireUsable(u);
        event(u.getId(), "LOGIN_OAUTH", r.ip(), r.agent());
        return principal(u);
    }

    public List<Dto.SecurityEventView> events(UUID userId) {
        return securityEvents.recent(userId);
    }

    public PageResult<Dto.AdminUser> search(String q, int page) {
        var request = PageRequest.of(Math.max(page, 0), 20, Sort.by(Sort.Direction.DESC, "createdAt"));
        return PageResult.of(users.findByEmailContainingOrNameContainingIgnoreCase(q.toLowerCase(), q, request),
            u -> new Dto.AdminUser(u.getId(), u.getEmail(), u.getName(), u.getRole(), u.getStatus(), u.isEmailVerified(), u.isDemo(), u.getCreatedAt()));
    }

    @Transactional
    public void setStatus(UUID actor, UUID userId, String status) {
        User u = users.findById(userId).orElseThrow(ApiException::notFound);
        if (actor.equals(userId) || u.getRole().equals("ADMIN")) throw new ApiException(ErrorCode.INVALID_STATE);
        u.setStatus(status);
        event(userId, "ADMIN_" + status, null, null);
        if (status.equals("SUSPENDED")) revokeSessions(userId);
    }

    public static Dto.Principal principal(User u) {
        return new Dto.Principal(u.getId(), u.getEmail(), u.getName(), u.roles());
    }

    private static void requireUsable(User u) {
        if (u.getStatus().equals("SUSPENDED")) throw new ApiException(ErrorCode.ACCOUNT_SUSPENDED);
        if (!u.isEmailVerified()) throw new ApiException(ErrorCode.EMAIL_NOT_VERIFIED);
    }

    private static void checkPassword(String password, String email, String field) {
        String p = password.toLowerCase(Locale.ROOT);
        String local = email(email).split("@")[0];
        boolean weak = p.chars().distinct().count() < 5 || (local.length() >= 4 && p.contains(local)) || p.matches("(password|motdepasse|azerty|qwerty|123456).*");
        if (weak) throw ApiException.field(field, "WEAK_PASSWORD", "validation.weakPassword", Map.of());
    }

    private String issue(User u, String purpose, Duration ttl) {
        tokens.discard(u.getId(), purpose);
        String token = Hashes.randomToken();
        tokens.create(Hashes.sha256(token), u.getId(), purpose, Instant.now().plus(ttl));
        return token;
    }

    private User consume(String token, String purpose) {
        UUID id = tokens.use(Hashes.sha256(token), purpose).orElseThrow(() -> new ApiException(ErrorCode.INVALID_TOKEN));
        return users.findById(id).orElseThrow(() -> new ApiException(ErrorCode.INVALID_TOKEN));
    }

    private void mail(User u, String template, String path) {
        outbox.publish(Events.NOTIFY, new Events.Notify(null, u.getEmail(), u.getLanguage(), template, "ACCOUNT", Map.of("name", u.getName()), appUrl + path));
    }

    /** The gateway rejects any session that started before this instant. */
    private void revokeSessions(UUID userId) {
        redis.opsForValue().set("fiq:sessions-revoked:" + userId, Long.toString(Instant.now().toEpochMilli()), Duration.ofDays(31));
    }

    private void event(UUID userId, String type, String ip, String agent) {
        securityEvents.add(userId, type, ip, agent);
    }
}
