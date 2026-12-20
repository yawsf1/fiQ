package ma.fiq.submission.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.sun.net.httpserver.HttpServer;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import ma.fiq.common.cache.JsonCache;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.json.JsonMapper;

/** The real HTTP clients against a local server that answers like Groq (primary) and OpenRouter (fallback). */
class AiRouterTest {
    private static final String GOOD = "{\"scam_probability\":0.92,\"category\":\"DELIVERY\",\"tactics\":[\"URGENCY\"],\"explanation\":\"A parcel fee asked through a link.\"}";
    private record Answer(int status, String body, long delayMs) {}

    private final JsonMapper json = new JsonMapper();
    private final Map<String, Deque<Answer>> script = Map.of("primary", new ArrayDeque<>(), "fallback", new ArrayDeque<>());
    private final List<String> calls = new ArrayList<>();
    private final List<String> bodies = new ArrayList<>();
    private HttpServer server;
    private AiRouter router;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor());
        server.createContext("/", x -> {
            String who = x.getRequestURI().getPath().split("/")[1];
            synchronized (calls) {
                calls.add(who);
                bodies.add(new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            }
            Answer a = script.get(who).isEmpty() ? ok(GOOD) : script.get(who).poll();
            try {
                Thread.sleep(a.delayMs);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            x.getResponseHeaders().add("Content-Type", "application/json");
            if (a.status == 429) x.getResponseHeaders().add("Retry-After", "30");
            byte[] out = a.body.getBytes(StandardCharsets.UTF_8);
            x.sendResponseHeaders(a.status, out.length);
            x.getResponseBody().write(out);
            x.close();
        });
        server.start();
        String base = "http://127.0.0.1:" + server.getAddress().getPort();
        JsonCache cache = mock();
        when(cache.get(anyString(), any(), org.mockito.ArgumentMatchers.<Class<Object>>any(), any())).thenAnswer(i -> i.<Supplier<?>>getArgument(3).get());
        router = new AiRouter(List.of(provider("primary", base), provider("fallback", base)), CircuitBreakerRegistry.ofDefaults(), new SimpleMeterRegistry(),
            mock(JdbcClient.class, RETURNS_DEEP_STUBS), cache, new AiOutputParser(json));
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private static AiProvider provider(String name, String base) {
        return new OpenAiCompatibleProvider(name, base + "/" + name, "test-key", "test-model", Duration.ofSeconds(1));
    }

    private Answer ok(String content) {
        return new Answer(200, json.writeValueAsString(Map.of("id", "1", "object", "chat.completion", "created", 1, "model", "test-model",
            "choices", List.of(Map.of("index", 0, "finish_reason", "stop", "message", Map.of("role", "assistant", "content", content))),
            "usage", Map.of("prompt_tokens", 10, "completion_tokens", 5, "total_tokens", 15))), 0);
    }

    private static Answer error(int status) {
        return new Answer(status, "{\"error\":{\"message\":\"no\",\"type\":\"x\"}}", 0);
    }

    @Test
    void primaryAnswers() {
        var a = router.assess("colis", "fr", List.of()).orElseThrow();
        assertThat(a.provider()).isEqualTo("primary");
        assertThat(a.score()).isEqualTo(0.92);
        assertThat(calls).containsExactly("primary");
        assertThat(bodies.getFirst()).contains("json_object").contains("MSG-");
    }

    @Test
    void serverErrorFallsBack() {
        script.get("primary").add(error(500));
        assertThat(router.assess("colis", "fr", List.of()).orElseThrow().provider()).isEqualTo("fallback");
    }

    @Test
    void rateLimitFallsBackAndIsRespectedAfterwards() {
        script.get("primary").add(error(429));
        assertThat(router.assess("a", "fr", List.of()).orElseThrow().provider()).isEqualTo("fallback");
        assertThat(router.circuit(router.providers().getFirst())).isEqualTo("RATE_LIMITED");
        assertThat(router.assess("b", "fr", List.of()).orElseThrow().provider()).isEqualTo("fallback");
        assertThat(calls).containsExactly("primary", "fallback", "fallback");
    }

    @Test
    void timeoutFallsBack() {
        script.get("primary").add(new Answer(200, "{}", 1800));
        assertThat(router.assess("colis", "fr", List.of()).orElseThrow().provider()).isEqualTo("fallback");
    }

    @Test
    void invalidOutputGetsOneRepairThenFallsBack() {
        script.get("primary").add(ok("Sure! This is a scam."));
        assertThat(router.assess("a", "fr", List.of()).orElseThrow().provider()).isEqualTo("primary");
        assertThat(calls).containsExactly("primary", "primary");
        script.get("primary").addAll(List.of(ok("no"), ok("still no")));
        assertThat(router.assess("b", "fr", List.of()).orElseThrow().provider()).isEqualTo("fallback");
    }

    @Test
    void repeatedFailuresOpenTheCircuit() {
        for (int i = 0; i < 4; i++) script.get("primary").add(error(500));
        for (int i = 0; i < 5; i++) router.assess("m" + i, "fr", List.of());
        assertThat(router.circuit(router.providers().getFirst())).isEqualTo("OPEN");
        assertThat(calls.stream().filter("primary"::equals).count()).isEqualTo(3);
    }

    @Test
    void nobodyAnswersMeansNoOpinion() {
        script.get("primary").add(error(500));
        script.get("fallback").add(error(503));
        assertThat(router.assess("colis", "fr", List.of())).isEmpty();
    }

    @Test
    void theGuessesOfFiqTravelWithTheMessage() {
        assertThat(router.assess("colis", "fr", List.of("parcel-fee", "toll")).orElseThrow().scam()).isNull();
        assertThat(bodies.getFirst()).contains("Known scams: parcel-fee, toll");
    }

    @Test
    void aQuestionIsShortFencedAndRefusedWhenTheAllowanceIsSpent() {
        script.get("primary").add(ok("{\"topic\":\"none\",\"on_subject\":true,\"calls_it_safe\":false,\"answer\":\"Ask your branch.\"}"));
        assertThat(router.answer("colis", "et si ?", "facts", "fr", java.util.Set.of("PAID"), () -> true).orElseThrow().text()).isEqualTo("Ask your branch.");
        assertThat(bodies.getFirst()).contains("ASK-").contains("Topics: PAID").contains("\"max_tokens\":700");
        assertThat(router.answer("colis", "autre", "facts", "fr", java.util.Set.of("PAID"), () -> false)).isEmpty();
        assertThat(calls).hasSize(1);
    }
}
