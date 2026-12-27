package ma.fiq.trust.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import ma.fiq.common.error.ApiException;
import ma.fiq.common.error.ErrorCode;
import ma.fiq.common.security.Actor;
import ma.fiq.common.security.Hashes;
import ma.fiq.trust.model.Dto.*;
import ma.fiq.trust.repository.KeyRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.web.util.matcher.IpAddressMatcher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Keys look like {@code fiq_<8 public chars>_<secret>}. Only a peppered HMAC of the whole key is stored. */
@Service
public class KeyService {
    private static final int PER_MINUTE = 120;

    public record Client(UUID keyId, UUID orgId, Set<Scope> scopes, List<String> allowedAddresses) {}

    private final KeyRepository keys;
    private final StringRedisTemplate redis;
    private final String pepper;

    public KeyService(KeyRepository keys, StringRedisTemplate redis, @Value("${fiq.pepper}") String pepper) {
        this.keys = keys;
        this.redis = redis;
        this.pepper = pepper;
    }

    public List<KeyView> list(UUID orgId) {
        return keys.list(orgId);
    }

    @Transactional
    public NewKey create(UUID orgId, String name, Set<Scope> scopes, Duration ttl, boolean simulator, List<String> allowedAddresses) {
        allowedAddresses.forEach(KeyService::range);
        if (!simulator && keys.countActive(orgId) >= 10) throw new ApiException(ErrorCode.PLAN_LIMIT);
        String prefix = "fiq_" + Hashes.sha256(Hashes.randomToken()).substring(0, 8);
        String secret = prefix + "_" + Hashes.randomToken();
        UUID id = UUID.randomUUID();
        keys.create(id, orgId, name.strip(), prefix, Hashes.hmac(secret, pepper), scopes, simulator, Actor.current().id(), ttl == null ? null : Timestamp.from(Instant.now().plus(ttl)), allowedAddresses);
        audit(orgId, simulator ? "SIMULATOR_KEY" : "KEY_CREATED", name);
        return new NewKey(get(orgId, id), secret);
    }

    /** One address or a range such as 196.200.10.0/24. Names are refused: whoever controls the name would control the key. */
    private static IpAddressMatcher range(String value) {
        try {
            return new IpAddressMatcher(value);
        } catch (IllegalArgumentException e) {
            throw ApiException.field("allowedAddresses", "INVALID_ADDRESS", "validation.invalidAddress", java.util.Map.of());
        }
    }

    private KeyView get(UUID orgId, UUID id) {
        return keys.find(orgId, id).orElseThrow(ApiException::notFound);
    }

    @Transactional
    public void revoke(UUID orgId, UUID id) {
        KeyView k = get(orgId, id);
        if (keys.revoke(id) == 0) throw new ApiException(ErrorCode.INVALID_STATE);
        audit(orgId, "KEY_REVOKED", k.name());
    }

    /** The old key keeps working for 24 hours so a deployment can switch over. */
    @Transactional
    public NewKey rotate(UUID orgId, UUID id) {
        KeyView old = get(orgId, id);
        if (old.revokedAt() != null) throw new ApiException(ErrorCode.INVALID_STATE);
        NewKey fresh = create(orgId, old.name(), Set.copyOf(old.scopes()), old.expiresAt() == null ? null : Duration.between(old.createdAt(), old.expiresAt()), false, old.allowedAddresses());
        keys.expireTomorrow(id);
        audit(orgId, "KEY_ROTATED", old.name());
        return fresh;
    }

    /** Checks the key, where it is used from, what it may do, and that it is not calling too fast. */
    public Client admit(String raw, Scope scope, String address) {
        Client c = authenticate(raw);
        if (!c.allowedAddresses().isEmpty() && (address == null || c.allowedAddresses().stream().noneMatch(a -> range(a).matches(address)))) throw new ApiException(ErrorCode.ACCESS_DENIED);
        if (!c.scopes().contains(scope)) throw new ApiException(ErrorCode.MISSING_SCOPE, java.util.Map.of("scope", scope));
        String bucket = "fiq:rate:key:" + c.keyId() + ":" + System.currentTimeMillis() / 60_000;
        Long n = redis.opsForValue().increment(bucket);
        if (n != null && n == 1) redis.expire(bucket, Duration.ofMinutes(2));
        if (n != null && n > PER_MINUTE) throw new ApiException(ErrorCode.RATE_LIMITED);
        return c;
    }

    public Client authenticate(String raw) {
        if (raw == null || raw.length() > 100 || !raw.matches("fiq_[0-9a-f]{8}_[A-Za-z0-9_-]{43}")) throw new ApiException(ErrorCode.INVALID_API_KEY);
        KeyRepository.Stored k = keys.usable(raw.substring(0, 12)).orElse(null);
        boolean ok = MessageDigest.isEqual(Hashes.hmac(raw, pepper).getBytes(StandardCharsets.UTF_8), (k == null ? "" : k.hash()).getBytes(StandardCharsets.UTF_8));
        if (k == null || !ok) throw new ApiException(ErrorCode.INVALID_API_KEY);
        keys.touch(k.id());
        return new Client(k.id(), k.org(), Arrays.stream(k.scopes()).map(Scope::valueOf).collect(java.util.stream.Collectors.toSet()), k.allowedAddresses());
    }

    public void audit(UUID orgId, String action, String detail) {
        keys.addAudit(orgId, Actor.current().name(), action, detail);
    }

    public List<AuditItem> auditOf(UUID orgId) {
        return keys.audit(orgId);
    }
}
