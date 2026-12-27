package ma.fiq.gateway;



import java.io.Serializable;
import java.util.List;
import java.util.UUID;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * The only thing kept in the server-side session. The browser holds an opaque cookie.
 * Redis holds it under this full class name: moving the class would end every open session.
 */
public record SessionUser(UUID id, String email, String name, List<String> roles) implements Serializable {
    public static SessionUser current() {
        return SecurityContextHolder.getContext().getAuthentication() instanceof Token t ? t.user : null;
    }

    public static class Token extends AbstractAuthenticationToken {
        private final SessionUser user;

        public Token(SessionUser user) {
            super(user.roles.stream().map(r -> new SimpleGrantedAuthority("ROLE_" + r)).toList());
            this.user = user;
            setAuthenticated(true);
        }

        @Override
        public Object getCredentials() {
            return null;
        }

        @Override
        public Object getPrincipal() {
            return user;
        }

        @Override
        public String getName() {
            return user.id.toString(); // indexes sessions by user, which makes "sign out everywhere" possible
        }
    }
}
