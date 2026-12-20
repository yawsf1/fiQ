package ma.fiq.common.security;

import java.util.List;
import java.util.UUID;
import ma.fiq.common.error.ApiException;
import ma.fiq.common.error.ErrorCode;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/** The authenticated human behind the current request. */
public record Actor(UUID id, String email, String name, List<String> roles) {
    public static Actor current() {
        if (SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken token
            && !token.getToken().getSubject().startsWith("service:")) {
            var jwt = token.getToken();
            return new Actor(UUID.fromString(jwt.getSubject()), jwt.getClaimAsString("email"), jwt.getClaimAsString("name"), jwt.getClaimAsStringList("roles"));
        }
        throw new ApiException(ErrorCode.UNAUTHENTICATED);
    }

    public boolean has(String role) {
        return roles.contains(role);
    }
}
