package ma.fiq.trust.service;



import java.time.Duration;
import java.util.Set;
import java.util.UUID;
import ma.fiq.common.cache.JsonCache;
import ma.fiq.common.client.ServiceClient;
import ma.fiq.common.error.ApiException;
import ma.fiq.common.error.ErrorCode;
import ma.fiq.common.security.Actor;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;

/** The account service owns membership and plans; this asks it every time authority matters. */
@Component
public class Organizations {
    public record Entitlements(String plan, int monthlyCalls) {}
    public record Membership(String role, String orgName, Entitlements entitlements) {}

    public static final Set<String> KEY_MANAGERS = Set.of("OWNER", "ADMIN", "DEVELOPER");
    public static final Set<String> ANALYSTS = Set.of("OWNER", "ADMIN", "DEVELOPER", "ANALYST");
    public static final Set<String> ANY = Set.of("OWNER", "ADMIN", "DEVELOPER", "ANALYST", "VIEWER");

    private final ServiceClient accounts;
    private final JsonCache cache;

    public Organizations(ServiceClient accountClient, JsonCache cache) {
        this.accounts = accountClient;
        this.cache = cache;
    }

    public Membership require(UUID orgId, Set<String> roles) {
        Membership m;
        try {
            m = accounts.call(c -> c.get().uri("/internal/orgs/{o}/members/{u}", orgId, Actor.current().id()).retrieve().body(Membership.class));
        } catch (HttpClientErrorException.NotFound e) {
            throw ApiException.notFound();
        }
        if (m == null || !roles.contains(m.role())) throw new ApiException(ErrorCode.ACCESS_DENIED);
        return m;
    }

    public Entitlements entitlements(UUID orgId) {
        return cache.get("org:" + orgId + ":entitlements", Duration.ofSeconds(60), Entitlements.class,
            () -> accounts.call(c -> c.get().uri("/internal/orgs/{o}/entitlements", orgId).retrieve().body(Entitlements.class)));
    }

    public void forget(UUID orgId) {
        cache.evict("org:" + orgId + ":");
    }
}
