package ma.fiq.gateway.security;



import java.util.List;
import ma.fiq.common.error.ErrorCode;
import ma.fiq.common.error.ErrorWriter;
import ma.fiq.common.security.Hashes;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;

/** Fixed windows in Redis, shared by every gateway instance. The key is hashed, so Redis holds no address, user or API key. */
public class RateLimiter {
    /** @param closed refuse when Redis cannot count: for actions that are guessed, send email or cost money. */
    public record Rule(String name, int limit, int seconds, boolean closed) {}

    /** What to answer instead of doing the work. */
    public record Refusal(ErrorCode code, long retryAfter) {
        void write(jakarta.servlet.http.HttpServletResponse response, ErrorWriter errors) throws java.io.IOException {
            response.setHeader("Retry-After", Long.toString(retryAfter));
            errors.write(response, code, java.util.Map.of("retryAfter", retryAfter));
        }
    }

    private static final Logger log = LoggerFactory.getLogger(RateLimiter.class);
    private static final DefaultRedisScript<Long> HIT = new DefaultRedisScript<>("local n = redis.call('INCR', KEYS[1]) if n == 1 then redis.call('EXPIRE', KEYS[1], ARGV[1]) end return n", Long.class);
    private final StringRedisTemplate redis;
    private final int factor;

    public RateLimiter(StringRedisTemplate redis, int factor) {
        this.redis = redis;
        this.factor = factor;
    }

    /** Counts one call; null means it may go on. */
    public Refusal hit(Rule rule, String who) {
        long now = System.currentTimeMillis() / 1000;
        try {
            Long n = redis.execute(HIT, List.of("fiq:rate:" + rule.name + ":" + Hashes.sha256(who).substring(0, 20) + ":" + now / rule.seconds), Integer.toString(rule.seconds));
            return n != null && n > (long) rule.limit * factor ? new Refusal(ErrorCode.RATE_LIMITED, rule.seconds - now % rule.seconds) : null;
        } catch (RuntimeException e) {
            log.error("Rate limiter unavailable: {}", e.getClass().getSimpleName());
            return rule.closed ? new Refusal(ErrorCode.SERVICE_UNAVAILABLE, 10) : null;
        }
    }
}
