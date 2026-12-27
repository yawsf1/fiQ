package ma.fiq.gateway.security;



import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import ma.fiq.common.error.ErrorCode;
import ma.fiq.common.error.ErrorWriter;
import ma.fiq.gateway.security.RateLimiter.Refusal;
import ma.fiq.gateway.security.RateLimiter.Rule;
import org.springframework.http.HttpHeaders;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * The outer limits, counted before any work is done. Browsers are counted by network address, which the reverse proxy
 * sets (a forged X-Forwarded-For is overwritten there); banks by API key. {@link UserLimitFilter} adds the limits per
 * signed-in person. Also caps JSON body size.
 */
public class RateLimitFilter extends OncePerRequestFilter {
    private static final int MAX_JSON = 64 * 1024;
    private static final Rule LOGIN = new Rule("login", 12, 60, true);
    private static final Rule EXTERNAL = new Rule("oidc", 20, 60, true);
    private static final Rule ACCOUNT = new Rule("account", 10, 300, true);
    private static final Rule GUEST = new Rule("guest", 10, 600, true);
    private static final Rule QUICK = new Rule("quick", 10, 60, true);
    /** The public check may ask a paid model, so one address also has an hourly ceiling. */
    private static final Rule QUICK_HOUR = new Rule("quick-hour", 60, 3600, true);
    private static final Rule ASK = new Rule("ask", 12, 60, true);
    private static final Rule SUBMIT = new Rule("submit", 20, 60, true);
    private static final Rule DEFAULT = new Rule("default", 400, 60, false);
    /** A bank calls from few addresses on behalf of many customers: its key has the real limit, the address a wide one. */
    private static final Rule TRUST_KEY = new Rule("trust-key", 600, 60, false);
    private static final Rule TRUST_ADDRESS = new Rule("trust-address", 1500, 60, false);
    private static final Rule TRUST_NO_KEY = new Rule("trust-no-key", 30, 60, false);

    private record Count(Rule rule, String who) {}

    private final RateLimiter limiter;
    private final ErrorWriter errors;
    private final String appUrl;

    public RateLimitFilter(RateLimiter limiter, ErrorWriter errors, String appUrl) {
        this.limiter = limiter;
        this.errors = errors;
        this.appUrl = appUrl;
    }

    private static List<Count> counts(HttpServletRequest request) {
        String path = request.getRequestURI();
        String address = request.getRemoteAddr();
        if (path.startsWith("/api/trust/")) {
            String key = request.getHeader(HttpHeaders.AUTHORIZATION);
            return key == null ? List.of(new Count(TRUST_NO_KEY, address)) : List.of(new Count(TRUST_ADDRESS, address), new Count(TRUST_KEY, key));
        }
        List<Count> all = new ArrayList<>(List.of(new Count(DEFAULT, address)));
        if (path.startsWith("/api/v1/auth/oidc/")) all.add(new Count(EXTERNAL, address));
        if (request.getMethod().equals("POST")) {
            if (path.equals("/api/v1/auth/login")) all.add(new Count(LOGIN, address));
            else if (path.equals("/api/v1/auth/guest")) all.add(new Count(GUEST, address));
            else if (path.startsWith("/api/v1/public/identity/")) all.add(new Count(ACCOUNT, address));
            else if (path.equals("/api/v1/public/quick-check")) all.addAll(List.of(new Count(QUICK, address), new Count(QUICK_HOUR, address)));
            else if (path.equals("/api/v1/public/questions")) all.addAll(List.of(new Count(ASK, address), new Count(QUICK_HOUR, address)));
            else if (path.startsWith("/api/v1/submissions")) all.add(new Count(SUBMIT, address));
        }
        return all;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return request.getRequestURI().startsWith("/actuator");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain) throws ServletException, IOException {
        String type = request.getContentType();
        if (request.getContentLengthLong() > MAX_JSON && (type == null || !type.startsWith("multipart/"))) {
            errors.write(response, ErrorCode.PAYLOAD_TOO_LARGE);
            return;
        }
        for (Count c : counts(request)) {
            Refusal refusal = limiter.hit(c.rule, c.who);
            if (refusal == null) continue;
            // The browser itself opens this address, so the person must land on a page and not on JSON.
            if (c.rule == EXTERNAL) response.sendRedirect(appUrl + "/login?error=busy");
            else refusal.write(response, errors);
            return;
        }
        chain.doFilter(request, response);
    }
}
