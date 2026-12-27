package ma.fiq.gateway.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import ma.fiq.common.error.ErrorCode;
import ma.fiq.common.error.ErrorWriter;
import ma.fiq.gateway.SessionUser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.config.oauth2.client.CommonOAuth2Provider;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.ClientRegistrations;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;
import org.springframework.web.filter.OncePerRequestFilter;

@Configuration(proxyBeanMethods = false)
public class GatewaySecurity {
    @Bean
    public SecurityContextRepository securityContexts() {
        return new HttpSessionSecurityContextRepository();
    }

    private static final Logger log = LoggerFactory.getLogger(GatewaySecurity.class);

    /**
     * OIDC is available only when configured. Google by default, any issuer through FIQ_OIDC_ISSUER.
     * It is optional, so an issuer that cannot be used turns it off instead of stopping the gateway.
     */
    @Bean
    public ClientRegistrationRepository clients(@Value("${fiq.oidc.client-id}") String id, @Value("${fiq.oidc.client-secret}") String secret, @Value("${fiq.oidc.issuer}") String issuer, @Value("${fiq.app-url}") String appUrl) {
        if (id.isBlank()) return registration -> null;
        ClientRegistration.Builder b;
        try {
            b = issuer.isBlank() ? CommonOAuth2Provider.GOOGLE.getBuilder("oidc") : ClientRegistrations.fromIssuerLocation(issuer).registrationId("oidc");
        } catch (RuntimeException e) {
            log.error("External sign-in is off: FIQ_OIDC_ISSUER is not a usable issuer. Leave it empty for Google.", e);
            return registration -> null;
        }
        return new InMemoryClientRegistrationRepository(b.clientId(id).clientSecret(secret).scope("openid", "email", "profile").redirectUri(appUrl + "/api/v1/auth/oidc/callback").build());
    }

    /** Machine clients: no session, no cookies, therefore no CSRF. The trust service authenticates the key. */
    @Bean
    @Order(1)
    public SecurityFilterChain trustApi(HttpSecurity http) throws Exception {
        return http.securityMatcher("/api/trust/**").csrf(c -> c.disable()).sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS)).authorizeHttpRequests(a -> a.anyRequest().permitAll()).build();
    }

    @Bean
    @Order(2)
    public SecurityFilterChain browser(HttpSecurity http, ErrorWriter errors, SecurityContextRepository contexts, StringRedisTemplate redis, RateLimiter limiter, ObjectProvider<OidcSuccess> oidc, ClientRegistrationRepository clients) throws Exception {
        http
            .csrf(c -> c.spa())
            .securityContext(s -> s.securityContextRepository(contexts))
            .requestCache(r -> r.disable())
            .logout(l -> l.disable())
            .formLogin(f -> f.disable())
            .httpBasic(b -> b.disable())
            .headers(h -> h
                .contentSecurityPolicy(p -> p.policyDirectives("default-src 'none'; frame-ancestors 'none'"))
                .referrerPolicy(r -> r.policy(ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN)))
            .addFilterAfter(new RevocationFilter(redis, errors), org.springframework.security.web.context.SecurityContextHolderFilter.class)
            .addFilterAfter(new UserLimitFilter(limiter, errors), org.springframework.security.web.access.intercept.AuthorizationFilter.class)
            .authorizeHttpRequests(a -> a
                // Like the pages: somebody who is signed in neither registers nor asks for a forgotten password.
                .requestMatchers("/api/v1/public/identity/register", "/api/v1/public/identity/forgot-password").anonymous()
                .requestMatchers("/api/v1/public/**", "/api/v1/auth/**", "/actuator/health/**", "/actuator/prometheus", "/api/docs/**", "/error").permitAll()
                .requestMatchers("/api/v1/admin/**").hasAnyRole("ADMIN", "MODERATOR")
                .requestMatchers("/api/v1/**").hasRole("USER")
                .anyRequest().denyAll())
            .exceptionHandling(x -> x
                .authenticationEntryPoint((q, r, e) -> errors.write(r, ErrorCode.UNAUTHENTICATED))
                .accessDeniedHandler((q, r, e) -> errors.write(r, e instanceof CsrfException ? ErrorCode.CSRF_REJECTED : ErrorCode.ACCESS_DENIED)));
        if (clients.findByRegistrationId("oidc") != null) {
            OidcSuccess success = oidc.getObject();
            http.oauth2Login(o -> o
                .authorizationEndpoint(e -> e.baseUri("/api/v1/auth/oidc/start"))
                .redirectionEndpoint(e -> e.baseUri("/api/v1/auth/oidc/callback"))
                .successHandler(success)
                .failureHandler((q, r, e) -> r.sendRedirect(success.appUrl() + "/login?error=oidc")));
        }
        return http.build();
    }

    /** However busy it is, a session ends after a day: a stolen cookie or a forgotten computer does not stay useful. */
    private static final long LONGEST_SESSION = Duration.ofHours(24).toMillis();

    /** Ends sessions that are too old, or that began before the user's last password change or suspension. */
    public static class RevocationFilter extends OncePerRequestFilter {
        private final StringRedisTemplate redis;
        private final ErrorWriter errors;

        RevocationFilter(StringRedisTemplate redis, ErrorWriter errors) {
            this.redis = redis;
            this.errors = errors;
        }

        @Override
        protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain) throws jakarta.servlet.ServletException, IOException {
            SessionUser user = SessionUser.current();
            var session = request.getSession(false);
            if (user != null && session != null) {
                String since = redis.opsForValue().get("fiq:sessions-revoked:" + user.id());
                Object started = session.getAttribute("authenticatedAt");
                if (!(started instanceof Long at) || now() - at > LONGEST_SESSION || since != null && at <= Long.parseLong(since)) {
                    session.invalidate();
                    SecurityContextHolder.clearContext();
                    errors.write(response, ErrorCode.UNAUTHENTICATED);
                    return;
                }
            }
            chain.doFilter(request, response);
        }
    }

    public static void clearCookie(HttpServletResponse response, String name) {
        Cookie c = new Cookie(name, "");
        c.setPath("/");
        c.setMaxAge(0);
        response.addCookie(c);
    }

    public static long now() {
        return Instant.now().toEpochMilli();
    }
}
