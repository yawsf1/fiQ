package ma.fiq.gateway.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Set;
import ma.fiq.common.error.ErrorWriter;
import ma.fiq.gateway.SessionUser;
import ma.fiq.gateway.security.RateLimiter.Refusal;
import ma.fiq.gateway.security.RateLimiter.Rule;
import org.springframework.web.filter.OncePerRequestFilter;

/** Limits per signed-in person, whatever network they use. Runs after authorization, so refused calls do not count. */
public class UserLimitFilter extends OncePerRequestFilter {
    private static final Rule READ = new Rule("user-read", 300, 60, false);
    private static final Rule WRITE = new Rule("user-write", 60, 60, false);
    private static final Rule PASSWORD = new Rule("user-password", 5, 300, true);
    private static final Rule SUBMIT = new Rule("user-submit", 15, 60, true);
    private static final Rule REPORT = new Rule("user-report", 20, 600, true);
    /** Everything that ends in another person's mailbox. */
    private static final Rule MAIL = new Rule("user-mail", 20, 600, true);
    private static final Rule BILLING = new Rule("user-billing", 30, 600, true);
    private static final Rule KEYS = new Rule("user-keys", 20, 600, true);

    private final RateLimiter limiter;
    private final ErrorWriter errors;

    public UserLimitFilter(RateLimiter limiter, ErrorWriter errors) {
        this.limiter = limiter;
        this.errors = errors;
    }

    public static Rule rule(String method, String path) {
        if (Set.of("GET", "HEAD", "OPTIONS").contains(method)) return READ;
        if (method.equals("POST")) {
            if (path.equals("/api/v1/identity/password")) return PASSWORD;
            if (path.startsWith("/api/v1/submissions")) return SUBMIT;
            if (path.startsWith("/api/v1/indicators/")) return REPORT;
            if (path.equals("/api/v1/family/invitations") || path.equals("/api/v1/family/alerts") || path.matches("/api/v1/orgs/[^/]+/invitations")) return MAIL;
            if (path.startsWith("/api/v1/billing/") || path.equals("/api/v1/orgs")) return BILLING;
            if (path.matches("/api/v1/orgs/[^/]+/(?:keys|simulator-key).*")) return KEYS;
        }
        return WRITE;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain) throws ServletException, IOException {
        SessionUser user = SessionUser.current();
        if (user != null) {
            Refusal refusal = limiter.hit(rule(request.getMethod(), request.getRequestURI()), user.id().toString());
            if (refusal != null) {
                refusal.write(response, errors);
                return;
            }
        }
        chain.doFilter(request, response);
    }
}
