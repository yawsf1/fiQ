package ma.fiq.common.cache;

import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.json.JsonMapper;

/**
 * Explicit read-through cache. Keys always name their tenant or say "public", so one organization can never read
 * another's entry. Redis being down degrades to a direct load.
 */
public class JsonCache {
    private static final Logger log = LoggerFactory.getLogger(JsonCache.class);
    private final StringRedisTemplate redis;
    private final JsonMapper json;
    private final MeterRegistry metrics;
    private final String prefix;

    public JsonCache(StringRedisTemplate redis, JsonMapper json, MeterRegistry metrics, String service) {
        this.redis = redis;
        this.json = json;
        this.metrics = metrics;
        this.prefix = "fiq:cache:" + service + ":";
    }

    public <T> T get(String key, Duration ttl, Class<T> type, Supplier<T> load) {
        return get(key, ttl, json.constructType(type), load);
    }

    public <T> T get(String key, Duration ttl, JavaType type, Supplier<T> load) {
        try {
            String hit = redis.opsForValue().get(prefix + key);
            metrics.counter("fiq.cache", "result", hit == null ? "miss" : "hit").increment();
            if (hit != null) return json.readValue(hit, type);
        } catch (RuntimeException e) {
            log.warn("Cache read failed: {}", e.getClass().getSimpleName());
        }
        T value = load.get();
        if (value != null) {
            try {
                redis.opsForValue().set(prefix + key, json.writeValueAsString(value), ttl);
            } catch (RuntimeException e) {
                log.warn("Cache write failed: {}", e.getClass().getSimpleName());
            }
        }
        return value;
    }

    /** Waits for the commit, otherwise a reader could cache the old state again in between. */
    public void evict(String keyPrefix) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    drop(keyPrefix);
                }
            });
        } else drop(keyPrefix);
    }

    private void drop(String keyPrefix) {
        try (var cursor = redis.scan(ScanOptions.scanOptions().match(prefix + keyPrefix + "*").count(200).build())) {
            cursor.forEachRemaining(redis::delete);
        } catch (RuntimeException e) {
            log.warn("Cache eviction failed: {}", e.getClass().getSimpleName());
        }
    }
}
