package ma.fiq.gateway.service;

import ma.fiq.common.client.ServiceClient;
import ma.fiq.common.error.ApiException;
import ma.fiq.common.error.ErrorCode;
import ma.fiq.common.security.InternalTokens;
import ma.fiq.gateway.SessionUser;
import ma.fiq.gateway.model.Dto.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.stereotype.Service;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Signs people in through the identity service and gathers what the first page needs. */
@Service
public class AuthService {
    private final ServiceClient identity;
    private final ServiceClient accounts;
    private final ServiceClient protection;
    private final InternalTokens tokens;
    private final JsonMapper json;
    private final External oidc;
    private final boolean demo;
    private final boolean guests;
    private final String link;

    public AuthService(ServiceClient identityClient, ServiceClient accountClient, ServiceClient protectionClient, InternalTokens tokens, JsonMapper json,
                   ClientRegistrationRepository clients, @Value("${fiq.demo}") boolean demo, @Value("${fiq.guests}") boolean guests, @Value("${fiq.app-url}") String appUrl) {
        this.identity = identityClient;
        this.accounts = accountClient;
        this.protection = protectionClient;
        this.tokens = tokens;
        this.json = json;
        var client = clients.findByRegistrationId("oidc");
        this.oidc = client == null ? null : client.getProviderDetails().getAuthorizationUri().startsWith("https://accounts.google.com/") ? External.GOOGLE : External.OTHER;
        this.demo = demo;
        this.guests = guests;
        this.link = appUrl.startsWith("https://") ? appUrl : null;
    }

    public SessionUser login(LoginRequest r, String ip, String agent) {
        try {
            return identity.call(c -> c.post().uri("/internal/identity/login").body(new InternalLogin(r.email(), r.password(), ip, agent)).retrieve().body(SessionUser.class));
        } catch (RestClientResponseException e) {
            throw translate(e);
        }
    }

    /** For the demonstration: a fresh, empty account without a form. Off unless FIQ_GUESTS or FIQ_DEMO says otherwise. */
    public SessionUser guest(GuestRequest r, String ip, String agent) {
        if (!guests) throw ApiException.notFound();
        if (SessionUser.current() != null) throw new ApiException(ErrorCode.INVALID_STATE);
        return identity.call(c -> c.post().uri("/internal/identity/guest").body(new InternalGuest(r.language(), ip, agent)).retrieve().body(SessionUser.class));
    }

    private ApiException translate(RestClientResponseException e) {
        try {
            return new ApiException(ErrorCode.valueOf(json.readTree(e.getResponseBodyAsString()).path("error").path("code").stringValue()));
        } catch (RuntimeException x) {
            return new ApiException(ErrorCode.SERVICE_UNAVAILABLE);
        }
    }

    public Bootstrap bootstrap(SessionUser user) {
        return new Bootstrap(user == null ? null : me(user), oidc, demo, guests, link);
    }

    public Me me(SessionUser user) {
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
}
