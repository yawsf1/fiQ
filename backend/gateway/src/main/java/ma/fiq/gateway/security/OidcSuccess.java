package ma.fiq.gateway.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import ma.fiq.common.client.ServiceClient;
import ma.fiq.gateway.SessionUser;
import ma.fiq.gateway.service.Sessions;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;

/** Exchanges the provider's verified identity for a fiQ user, then stores only that in the session. */
@Component
public class OidcSuccess implements AuthenticationSuccessHandler {
    private static final Logger log = LoggerFactory.getLogger(OidcSuccess.class);
    private final ServiceClient identity;
    private final Sessions sessions;
    private final String appUrl;

    public OidcSuccess(ServiceClient identityClient, Sessions sessions, @Value("${fiq.app-url}") String appUrl) {
        this.identity = identityClient;
        this.sessions = sessions;
        this.appUrl = appUrl;
    }

    public String appUrl() {
        return appUrl;
    }

    public record Request(String provider, String subject, String email, String name, boolean emailVerified, String ip, String agent) {}

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response, Authentication authentication) throws IOException {
        OidcUser oidc = (OidcUser) authentication.getPrincipal();
        try {
            var body = new Request(oidc.getIssuer().toString(), oidc.getSubject(), oidc.getEmail(), oidc.getFullName(), Boolean.TRUE.equals(oidc.getEmailVerified()), request.getRemoteAddr(), request.getHeader("User-Agent"));
            SessionUser user = identity.call(c -> c.post().uri("/internal/identity/oauth").body(body).retrieve().body(SessionUser.class));
            sessions.start(user, request, response);
            response.sendRedirect(appUrl + "/check");
        } catch (RuntimeException e) {
            log.warn("OIDC sign-in refused: {}", e.getClass().getSimpleName());
            SecurityContextHolder.clearContext();
            if (request.getSession(false) != null) request.getSession(false).invalidate();
            response.sendRedirect(appUrl + "/login?error=oidc");
        }
    }
}
