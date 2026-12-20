package ma.fiq.gateway;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import ma.fiq.common.Limits;
import ma.fiq.common.client.ServiceClient;
import ma.fiq.common.error.ApiException;
import ma.fiq.common.error.ErrorCode;
import ma.fiq.common.security.InternalTokens;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@RestController
class AuthController {
    private final ServiceClient identity;
    private final ServiceClient accounts;
    private final ServiceClient protection;
    private final Sessions sessions;
    private final InternalTokens tokens;
    private final JsonMapper json;
    private final External oidc;
    private final boolean demo;
    private final boolean guests;
    private final String link;

    AuthController(ServiceClient identityClient, ServiceClient accountClient, ServiceClient protectionClient, Sessions sessions, InternalTokens tokens, JsonMapper json,
                   ClientRegistrationRepository clients, @Value("${fiq.demo}") boolean demo, @Value("${fiq.guests}") boolean guests, @Value("${fiq.app-url}") String appUrl) {
        this.identity = identityClient;
        this.accounts = accountClient;
        this.protection = protectionClient;
        this.sessions = sessions;
        this.tokens = tokens;
        this.json = json;
        var client = clients.findByRegistrationId("oidc");
        this.oidc = client == null ? null : client.getProviderDetails().getAuthorizationUri().startsWith("https://accounts.google.com/") ? External.GOOGLE : External.OTHER;
        this.demo = demo;
        this.guests = guests;
        this.link = appUrl.startsWith("https://") ? appUrl : null;
    }

    record LoginRequest(@NotBlank @Email @Size(max = Limits.EMAIL_MAX) String email, @NotBlank @Size(max = Limits.PASSWORD_MAX) String password) {}

    record InternalLogin(String email, String password, String ip, String agent) {}

    /** Everything the shell needs in one round trip. Optional parts are null when their service is down. */
    record Me(SessionUser user, JsonNode account, Integer unread) {}

    /** Which button the sign-in page shows; null when no external provider is configured. */
    enum External { GOOGLE, OTHER }

    /**
     * @param guests whether people may look around without registering
     * @param link   the public address other phones can open; null when this copy is only reachable from its own computer
     */
    record Bootstrap(Me me, External oidc, boolean demo, boolean guests, String link) {}

    record GuestRequest(@NotNull @Pattern(regexp = "en|fr|ar|ary") String language) {}

    record InternalGuest(String language, String ip, String agent) {}

    @PostMapping("/api/v1/auth/login")
    Me login(@Valid @RequestBody LoginRequest r, HttpServletRequest request, HttpServletResponse response) {
        SessionUser user;
        try {
            user = identity.call(c -> c.post().uri("/internal/identity/login").body(new InternalLogin(r.email(), r.password(), request.getRemoteAddr(), request.getHeader("User-Agent"))).retrieve().body(SessionUser.class));
        } catch (RestClientResponseException e) {
            throw translate(e);
        }
        sessions.start(user, request, response);
        return me(user);
    }

    /** For the demonstration: a fresh, empty account without a form. Off unless FIQ_GUESTS or FIQ_DEMO says otherwise. */
    @PostMapping("/api/v1/auth/guest")
    Me guest(@Valid @RequestBody GuestRequest r, HttpServletRequest request, HttpServletResponse response) {
        if (!guests) throw ApiException.notFound();
        if (SessionUser.current() != null) throw new ApiException(ErrorCode.INVALID_STATE);
        SessionUser user = identity.call(c -> c.post().uri("/internal/identity/guest").body(new InternalGuest(r.language(), request.getRemoteAddr(), request.getHeader("User-Agent"))).retrieve().body(SessionUser.class));
        sessions.start(user, request, response);
        return me(user);
    }

    private ApiException translate(RestClientResponseException e) {
        try {
            return new ApiException(ErrorCode.valueOf(json.readTree(e.getResponseBodyAsString()).path("error").path("code").stringValue()));
        } catch (RuntimeException x) {
            return new ApiException(ErrorCode.SERVICE_UNAVAILABLE);
        }
    }

    /** First call of every page load; touching the token makes the CSRF cookie appear. */
    @GetMapping("/api/v1/auth/session")
    Bootstrap session(CsrfToken csrf) {
        csrf.getToken();
        SessionUser user = SessionUser.current();
        return new Bootstrap(user == null ? null : me(user), oidc, demo, guests, link);
    }

    private Me me(SessionUser user) {
        String bearer = tokens.forUser(user.id(), user.email(), user.name(), user.roles());
        var account = new java.util.concurrent.FutureTask<>(() -> accounts.callOr(null, c -> c.get().uri("/api/v1/account/overview").headers(h -> h.setBearerAuth(bearer)).retrieve().body(JsonNode.class)));
        Thread.ofVirtual().start(account);
        record Unread(int unread) {}
        Unread unread = protection.callOr(null, c -> c.get().uri("/api/v1/notifications").headers(h -> h.setBearerAuth(bearer)).retrieve().body(Unread.class));
        try {
            return new Me(user, account.get(), unread == null ? null : unread.unread());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ApiException(ErrorCode.SERVICE_UNAVAILABLE);
        } catch (java.util.concurrent.ExecutionException e) {
            return new Me(user, null, unread == null ? null : unread.unread());
        }
    }

    private static SessionUser require() {
        SessionUser user = SessionUser.current();
        if (user == null) throw new ApiException(ErrorCode.UNAUTHENTICATED);
        return user;
    }

    @PostMapping("/api/v1/auth/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(HttpServletRequest request, HttpServletResponse response) {
        var session = request.getSession(false);
        if (session != null) session.invalidate();
        SecurityContextHolder.clearContext();
        GatewaySecurity.clearCookie(response, "FIQ_SESSION");
    }

    @GetMapping("/api/v1/auth/sessions")
    List<Sessions.View> sessions(HttpServletRequest request) {
        return sessions.list(require(), request.getSession().getId());
    }

    @DeleteMapping("/api/v1/auth/sessions/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void end(@PathVariable String id) {
        if (!sessions.end(require(), id)) throw ApiException.notFound();
    }
}
