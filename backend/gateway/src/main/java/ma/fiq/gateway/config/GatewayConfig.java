package ma.fiq.gateway.config;

import static org.springframework.cloud.gateway.server.mvc.filter.BeforeFilterFunctions.rewritePath;
import static org.springframework.cloud.gateway.server.mvc.filter.BeforeFilterFunctions.uri;
import static org.springframework.cloud.gateway.server.mvc.handler.GatewayRouterFunctions.route;
import static org.springframework.cloud.gateway.server.mvc.handler.HandlerFunctions.http;
import static org.springframework.web.servlet.function.RequestPredicates.path;

import java.time.Duration;
import java.util.List;
import java.util.function.Function;
import ma.fiq.common.client.ServiceClient;
import ma.fiq.common.client.ServiceClients;
import ma.fiq.common.error.ErrorWriter;
import ma.fiq.common.security.InternalTokens;
import ma.fiq.common.web.Correlation;
import ma.fiq.gateway.SessionUser;
import ma.fiq.gateway.security.RateLimitFilter;
import ma.fiq.gateway.security.RateLimiter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.session.data.redis.config.annotation.web.http.EnableRedisIndexedHttpSession;
import org.springframework.session.web.http.CookieSerializer;
import org.springframework.session.web.http.DefaultCookieSerializer;
import org.springframework.web.servlet.function.RouterFunction;
import org.springframework.web.servlet.function.ServerRequest;
import org.springframework.web.servlet.function.ServerResponse;

@Configuration(proxyBeanMethods = false)
@EnableRedisIndexedHttpSession(maxInactiveIntervalInSeconds = 43_200, redisNamespace = "fiq:session")
class GatewayConfig {
    @Bean
    CookieSerializer cookies(@Value("${fiq.secure-cookies}") boolean secure) {
        var c = new DefaultCookieSerializer();
        c.setCookieName("FIQ_SESSION");
        c.setUseHttpOnlyCookie(true);
        c.setUseSecureCookie(secure);
        c.setSameSite("Lax");
        c.setCookiePath("/");
        return c;
    }

    @Bean
    ServiceClient identityClient(ServiceClients clients, @Value("${fiq.services.identity}") String url) {
        return clients.to("identity", url, Duration.ofSeconds(15));
    }

    @Bean
    ServiceClient accountClient(ServiceClients clients, @Value("${fiq.services.account}") String url) {
        return clients.to("account", url, Duration.ofSeconds(3));
    }

    @Bean
    ServiceClient protectionClient(ServiceClients clients, @Value("${fiq.services.protection}") String url) {
        return clients.to("protection", url, Duration.ofSeconds(2));
    }

    @Bean
    RateLimiter rateLimiter(StringRedisTemplate redis, @Value("${fiq.rate-limit-factor}") int factor) {
        return new RateLimiter(redis, factor);
    }

    @Bean
    FilterRegistrationBean<RateLimitFilter> rateLimit(RateLimiter limiter, ErrorWriter errors, @Value("${fiq.app-url}") String appUrl) {
        var bean = new FilterRegistrationBean<>(new RateLimitFilter(limiter, errors, appUrl));
        bean.setOrder(Ordered.HIGHEST_PRECEDENCE + 10);
        return bean;
    }

    /** Replaces whatever identity headers the client sent with a token this gateway signs. */
    private static Function<ServerRequest, ServerRequest> identity(InternalTokens tokens) {
        return request -> {
            SessionUser user = SessionUser.current();
            return ServerRequest.from(request).headers(h -> {
                h.remove(HttpHeaders.AUTHORIZATION);
                h.remove(HttpHeaders.COOKIE);
                h.remove("X-XSRF-TOKEN");
                h.set("X-Client-Address", request.servletRequest().getRemoteAddr());
                h.set(Correlation.HEADER, Correlation.current());
                if (user != null) h.setBearerAuth(tokens.forUser(user.id(), user.email(), user.name(), user.roles()));
            }).build();
        };
    }

    private static RouterFunction<ServerResponse> to(String name, String url, InternalTokens tokens, String... paths) {
        var builder = route(name);
        for (String p : paths) builder = builder.route(path(p), http());
        return builder.before(uri(url)).before(identity(tokens)).build();
    }

    @Bean
    RouterFunction<ServerResponse> routes(InternalTokens tokens, @Value("${fiq.services.identity}") String identity, @Value("${fiq.services.account}") String account, @Value("${fiq.services.submission}") String submission,
                                          @Value("${fiq.services.intelligence}") String intelligence, @Value("${fiq.services.trust}") String trust, @Value("${fiq.services.protection}") String protection) {
        // Trust routes come first: they share the /orgs/{id} prefix with the account service.
        RouterFunction<ServerResponse> all = to("trust", trust, tokens, "/api/trust/v1/**", "/api/v1/orgs/{o}/keys/**", "/api/v1/orgs/{o}/simulator-key", "/api/v1/orgs/{o}/usage", "/api/v1/orgs/{o}/checks", "/api/v1/orgs/{o}/key-audit", "/api/v1/orgs/{o}/alerts/**", "/api/v1/public/network")
            .and(to("identity", identity, tokens, "/api/v1/public/identity/**", "/api/v1/identity/**", "/api/v1/admin/users/**"))
            .and(to("account", account, tokens, "/api/v1/account/**", "/api/v1/orgs/**", "/api/v1/invitations/**", "/api/v1/family/**", "/api/v1/billing/**", "/api/v1/public/plans", "/api/v1/admin/organizations/**"))
            .and(to("submission", submission, tokens, "/api/v1/submissions/**", "/api/v1/public/quick-check", "/api/v1/public/questions", "/api/v1/admin/submissions/**", "/api/v1/admin/ai"))
            .and(to("protection", protection, tokens, "/api/v1/incidents/**", "/api/v1/notifications/**", "/api/v1/public/first-aid/**"))
            .and(to("intelligence", intelligence, tokens, "/api/v1/public/radar", "/api/v1/public/campaigns/**", "/api/v1/indicators/**", "/api/v1/admin/queue", "/api/v1/admin/campaigns/**", "/api/v1/admin/reports/**",
                "/api/v1/admin/disputes/**", "/api/v1/admin/indicators/**", "/api/v1/admin/audit"));
        for (var s : List.of(new String[] {"identity", identity}, new String[] {"account", account}, new String[] {"submission", submission}, new String[] {"intelligence", intelligence}, new String[] {"trust", trust}, new String[] {"protection", protection})) {
            all = all.and(route("docs-" + s[0]).route(path("/api/docs/" + s[0]), http()).before(uri(s[1])).before(rewritePath("/api/docs/.*", "/v3/api-docs")).build());
        }
        return all;
    }
}
