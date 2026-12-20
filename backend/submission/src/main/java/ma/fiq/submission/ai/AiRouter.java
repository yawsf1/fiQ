package ma.fiq.submission.ai;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.micrometer.core.instrument.MeterRegistry;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import ma.fiq.common.cache.JsonCache;
import ma.fiq.common.security.Hashes;
import ma.fiq.common.text.TextNormalizer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Tries providers in order. A provider that is rate limited stays untouched until its own Retry-After passes; one that
 * keeps failing is skipped by its circuit breaker. When nobody answers, analysis continues on rules and intelligence.
 */
public class AiRouter {
    public static final String PROMPT_VERSION = "scam-v6";
    public static final String QUESTION_PROMPT = "question-v2";
    private static final Logger log = LoggerFactory.getLogger(AiRouter.class);
    private final List<AiProvider> providers;
    private final CircuitBreakerRegistry breakers;
    private final MeterRegistry metrics;
    private final JdbcClient jdbc;
    private final JsonCache cache;
    private final AiOutputParser parser;
    private final String system;
    private final String questions;
    private final Semaphore bulkhead = new Semaphore(4);
    private final Map<String, Long> pausedUntil = new ConcurrentHashMap<>();

    public AiRouter(List<AiProvider> providers, CircuitBreakerRegistry breakers, MeterRegistry metrics, JdbcClient jdbc, JsonCache cache, AiOutputParser parser) {
        this.providers = providers;
        this.breakers = breakers;
        this.metrics = metrics;
        this.jdbc = jdbc;
        this.cache = cache;
        this.parser = parser;
        this.system = prompt(PROMPT_VERSION);
        this.questions = prompt(QUESTION_PROMPT);
    }

    private static String prompt(String version) {
        try {
            return new ClassPathResource("prompts/" + version + ".txt").getContentAsString(StandardCharsets.UTF_8);
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    public List<AiProvider> providers() {
        return providers;
    }

    public String circuit(AiProvider p) {
        return pausedUntil.getOrDefault(p.name(), 0L) > System.currentTimeMillis() ? "RATE_LIMITED" : breaker(p).getState().name();
    }

    private CircuitBreaker breaker(AiProvider p) {
        return breakers.circuitBreaker("ai-" + p.name(), CircuitBreakerConfig.custom().slidingWindowSize(8).minimumNumberOfCalls(3).failureRateThreshold(50)
            .waitDurationInOpenState(Duration.ofSeconds(45)).permittedNumberOfCallsInHalfOpenState(1).build());
    }

    /**
     * Cached by content, answer language and prompt version, so the same message in capitals or with other accents is not paid for twice.
     * The key is a hash, so the cache never holds the message.
     *
     * @param scams fiQ's own best guesses when it cannot name the scam alone: choosing one costs a few words of a call that is made anyway
     */
    public Optional<AiAssessment> assess(String text, String locale, List<String> scams) {
        if (providers.isEmpty()) return Optional.empty();
        String key = "ai:" + PROMPT_VERSION + ":" + locale + ":" + Hashes.sha256(TextNormalizer.normalize(text));
        // The message is fenced with an unguessable marker so it cannot close its own quotation.
        String user = "Answer language: " + locale + (scams.isEmpty() ? "" : "\nKnown scams: " + String.join(", ", scams)) + "\n" + fenced("MSG", text);
        return Optional.ofNullable(cache.get(key, Duration.ofDays(1), AiAssessment.class, () -> route(new Request<>(PROMPT_VERSION, system, user, false, (p, raw) -> parser.parse(raw, scams)
            .map(o -> new AiAssessment(o.score(), o.category(), o.tactics(), o.explanation(), p.name(), p.model(), PROMPT_VERSION, o.scam()))))));
    }

    /**
     * Answers one question about one message. Only called when no checked answer fits.
     *
     * @param facts what fiQ found, as codes
     * @param allowed asked once, just before a call is really made: an answer from the cache is free and never counted
     */
    public Optional<AiOutputParser.Answer> answer(String text, String question, String facts, String locale, Set<String> topics, BooleanSupplier allowed) {
        if (providers.isEmpty()) return Optional.empty();
        String key = "ai:" + QUESTION_PROMPT + ":" + locale + ":" + Hashes.sha256(TextNormalizer.normalize(text) + "|" + TextNormalizer.normalize(question) + "|" + facts);
        String user = "Answer language: " + locale + "\n" + facts + "\nTopics: " + String.join(", ", topics) + "\n" + fenced("MSG", text) + "\n" + fenced("ASK", question);
        return Optional.ofNullable(cache.get(key, Duration.ofDays(1), AiOutputParser.Answer.class, () -> allowed.getAsBoolean() ? route(new Request<>(QUESTION_PROMPT, questions, user, true, (p, raw) -> parser.answer(raw, topics))) : null));
    }

    private static String fenced(String kind, String text) {
        String fence = kind + "-" + UUID.randomUUID();
        return "<" + fence + ">\n" + text + "\n</" + fence + ">";
    }

    private record Request<T>(String version, String system, String user, boolean brief, BiFunction<AiProvider, String, Optional<T>> read) {}

    private <T> T route(Request<T> r) {
        boolean acquired = false;
        try {
            acquired = bulkhead.tryAcquire(10, TimeUnit.SECONDS);
            if (!acquired) return null;
            for (AiProvider p : providers) {
                T a = attempt(p, r);
                if (a != null) return a;
            }
            return null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } finally {
            if (acquired) bulkhead.release();
        }
    }

    private <T> T attempt(AiProvider p, Request<T> r) {
        CircuitBreaker breaker = breaker(p);
        if (pausedUntil.getOrDefault(p.name(), 0L) > System.currentTimeMillis() || !breaker.tryAcquirePermission()) return null;
        long start = System.nanoTime();
        for (int round = 0; round < 2; round++) {
            try {
                var reply = p.complete(r.system, round == 0 ? r.user : r.user + "\nYour previous answer was not valid. Return only the JSON object described.", r.brief);
                var parsed = r.read.apply(p, reply.text());
                record(p, r.version, parsed.isPresent() ? "OK" : "INVALID_OUTPUT", start, reply.inputTokens(), reply.outputTokens());
                if (parsed.isPresent()) {
                    breaker.onSuccess(System.nanoTime() - start, TimeUnit.NANOSECONDS);
                    return parsed.get();
                }
            } catch (AiProvider.RateLimited e) {
                pausedUntil.put(p.name(), System.currentTimeMillis() + e.retryAfterSeconds * 1000);
                breaker.releasePermission();
                record(p, r.version, "RATE_LIMITED", start, 0, 0);
                return null;
            } catch (RuntimeException e) {
                log.warn("AI provider {} failed: {}", p.name(), e.getClass().getSimpleName());
                breaker.onError(System.nanoTime() - start, TimeUnit.NANOSECONDS, e);
                record(p, r.version, "ERROR", start, 0, 0);
                return null;
            }
        }
        breaker.onError(System.nanoTime() - start, TimeUnit.NANOSECONDS, new IllegalStateException("invalid output"));
        return null;
    }

    private void record(AiProvider p, String version, String outcome, long start, int in, int out) {
        long ms = (System.nanoTime() - start) / 1_000_000;
        metrics.timer("fiq.ai.latency", "provider", p.name(), "outcome", outcome).record(ms, TimeUnit.MILLISECONDS);
        metrics.counter("fiq.ai.tokens", "provider", p.name(), "direction", "input").increment(in);
        metrics.counter("fiq.ai.tokens", "provider", p.name(), "direction", "output").increment(out);
        jdbc.sql("insert into ai_call(provider, model, prompt_version, outcome, latency_ms, input_tokens, output_tokens) values (?, ?, ?, ?, ?, ?, ?)")
            .params(p.name(), p.model(), version, outcome, (int) ms, in, out).update();
    }
}
