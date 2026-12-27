package ma.fiq.gateway;



import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.stream.Collectors;
import ma.fiq.common.security.InternalTokens;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** A real gateway on a real port, in front of one recording upstream that plays every service. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class GatewayIT {
    private record Seen(String method, String path, Map<String, String> headers) {}

    private static final UUID USER = UUID.randomUUID();
    private static final Queue<Seen> seen = new ConcurrentLinkedQueue<>();
    private static HttpServer upstream;

    @LocalServerPort int port;
    @Autowired InternalTokens tokens;
    @Autowired StringRedisTemplate redis;
    private final HttpClient http = HttpClient.newHttpClient();
    private final String address = "203.0.113." + new Random().nextInt(1, 255);

    @DynamicPropertySource
    static void upstream(DynamicPropertyRegistry r) throws Exception {
        upstream = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        upstream.createContext("/", x -> {
            seen.add(new Seen(x.getRequestMethod(), x.getRequestURI().toString(), x.getRequestHeaders().entrySet().stream().collect(Collectors.toMap(e -> e.getKey().toLowerCase(), e -> e.getValue().getFirst()))));
            String body = new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            boolean refused = body.contains("wrong");
            String answer = !List.of("/internal/identity/login", "/internal/identity/guest").contains(x.getRequestURI().getPath()) ? "{}"
                : refused ? "{\"success\":false,\"error\":{\"code\":\"INVALID_CREDENTIALS\"}}"
                : "{\"id\":\"" + USER + "\",\"email\":\"a@b.test\",\"name\":\"A\",\"roles\":[\"USER\"]}";
            x.getResponseHeaders().add("Content-Type", "application/json");
            x.sendResponseHeaders(refused ? 401 : 200, answer.length());
            x.getResponseBody().write(answer.getBytes());
            x.close();
        });
        upstream.start();
        String url = "http://127.0.0.1:" + upstream.getAddress().getPort();
        r.add("fiq.guests", () -> true);
        for (String s : List.of("identity", "account", "submission", "intelligence", "trust", "protection")) r.add("fiq.services." + s, () -> url);
    }

    @AfterAll
    static void stop() {
        upstream.stop(0);
    }

    @BeforeEach
    void clean() {
        seen.clear();
        redis.delete(redis.keys("fiq:rate:*"));
        redis.delete("fiq:sessions-revoked:" + USER);
    }

    private HttpResponse<String> send(String method, String path, String body, String... headers) throws Exception {
        var r = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
            .method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
        if (body != null) r.header("Content-Type", "application/json");
        if (headers.length > 0) r.headers(headers);
        if (!List.of(headers).contains("X-Forwarded-For")) r.header("X-Forwarded-For", address);
        return http.send(r.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static String cookie(HttpResponse<?> r, String name) {
        return r.headers().allValues("set-cookie").stream().filter(c -> c.startsWith(name + "=")).map(c -> c.substring(name.length() + 1, c.indexOf(';'))).findFirst().orElse(null);
    }

    private record Browser(String session, String csrf) {
        String[] headers() {
            return new String[] {"Cookie", "FIQ_SESSION=" + session + "; XSRF-TOKEN=" + csrf, "X-XSRF-TOKEN", csrf};
        }
    }

    private Browser signIn() throws Exception {
        String csrf = cookie(send("GET", "/api/v1/auth/session", null), "XSRF-TOKEN");
        var r = send("POST", "/api/v1/auth/login", "{\"email\":\"a@b.test\",\"password\":\"right\"}", "Cookie", "XSRF-TOKEN=" + csrf, "X-XSRF-TOKEN", csrf);
        assertThat(r.statusCode()).isEqualTo(200);
        String raw = r.headers().allValues("set-cookie").stream().filter(c -> c.startsWith("FIQ_SESSION=")).findFirst().orElseThrow();
        assertThat(raw).contains("HttpOnly").contains("SameSite=Lax");
        return new Browser(cookie(r, "FIQ_SESSION"), csrf);
    }

    @Test
    void aGuestGetsASessionAndOneAddressCannotOpenMany() throws Exception {
        String csrf = cookie(send("GET", "/api/v1/auth/session", null), "XSRF-TOKEN");
        String[] headers = {"Cookie", "XSRF-TOKEN=" + csrf, "X-XSRF-TOKEN", csrf};
        assertThat(send("POST", "/api/v1/auth/guest", "{\"language\":\"ary\"}").statusCode()).as("without the CSRF token").isEqualTo(403);
        assertThat(send("POST", "/api/v1/auth/guest", "{\"language\":\"xx\"}", headers).statusCode()).isEqualTo(422);
        var r = send("POST", "/api/v1/auth/guest", "{\"language\":\"ary\"}", headers);
        assertThat(r.statusCode()).isEqualTo(200);
        assertThat(cookie(r, "FIQ_SESSION")).isNotBlank();
        assertThat(send("GET", "/api/v1/submissions", null, "Cookie", "FIQ_SESSION=" + cookie(r, "FIQ_SESSION")).statusCode()).isEqualTo(200);
        assertThat(untilLimited(600, 20, () -> send("POST", "/api/v1/auth/guest", "{\"language\":\"fr\"}", headers))).isLessThanOrEqualTo(10);
    }

    @Test
    void nothingPrivateIsReachableWithoutASession() throws Exception {
        for (String p : List.of("/api/v1/submissions", "/api/v1/admin/queue", "/api/v1/orgs", "/api/v1/billing")) {
            var r = send("GET", p, null);
            assertThat(r.statusCode()).as(p).isEqualTo(401);
            assertThat(r.body()).contains("UNAUTHENTICATED").contains("traceId");
        }
        for (String p : List.of("/internal/identity/login", "/actuator/env", "/v3/api-docs")) assertThat(send("GET", p, null).statusCode()).as(p).isIn(401, 403, 404);
        assertThat(seen).isEmpty();
    }

    @Test
    void identityIsWrittenByTheGatewayNeverByTheClient() throws Exception {
        Browser b = signIn();
        seen.clear();
        var r = send("GET", "/api/v1/submissions", null, "Cookie", "FIQ_SESSION=" + b.session, "Authorization", "Bearer forged", "X-Client-Address", "6.6.6.6");
        assertThat(r.statusCode()).isEqualTo(200);
        Seen s = seen.poll();
        assertThat(s.headers.get("x-client-address")).as("API keys limited to an address rely on it").isNotBlank().isNotEqualTo("6.6.6.6");
        assertThat(s.headers).doesNotContainKey("cookie");
        var jwt = tokens.decoder().decode(s.headers.get("authorization").substring(7));
        assertThat(jwt.getSubject()).isEqualTo(USER.toString());
        assertThat(s.headers).containsKey("x-correlation-id");
        assertThat(send("GET", "/api/v1/admin/queue", null, "Cookie", "FIQ_SESSION=" + b.session).statusCode()).isEqualTo(403);
    }

    @Test
    void changesNeedTheCsrfToken() throws Exception {
        Browser b = signIn();
        seen.clear();
        var r = send("POST", "/api/v1/submissions/text", "{}", "Cookie", "FIQ_SESSION=" + b.session);
        assertThat(r.statusCode()).isEqualTo(403);
        assertThat(r.body()).contains("CSRF_REJECTED");
        assertThat(seen).isEmpty();
        assertThat(send("POST", "/api/v1/submissions/text", "{}", b.headers()).statusCode()).isEqualTo(200);
    }

    @Test
    void signingInReplacesAPlantedSession() throws Exception {
        Browser first = signIn();
        var r = send("POST", "/api/v1/auth/login", "{\"email\":\"a@b.test\",\"password\":\"right\"}", first.headers());
        assertThat(cookie(r, "FIQ_SESSION")).isNotEqualTo(first.session);
        assertThat(send("GET", "/api/v1/submissions", null, first.headers()).statusCode()).isEqualTo(401);
    }

    @Test
    void signingOutAndRevokingEndTheSession() throws Exception {
        Browser b = signIn();
        assertThat(send("POST", "/api/v1/auth/logout", null, b.headers()).statusCode()).isEqualTo(204);
        assertThat(send("GET", "/api/v1/submissions", null, b.headers()).statusCode()).isEqualTo(401);
        Browser c = signIn();
        redis.opsForValue().set("fiq:sessions-revoked:" + USER, Long.toString(System.currentTimeMillis()));
        assertThat(send("GET", "/api/v1/submissions", null, c.headers()).statusCode()).isEqualTo(401);
    }

    @Test
    void aRefusedSignInKeepsItsReasonAndGuessingIsSlowedDown() throws Exception {
        String csrf = cookie(send("GET", "/api/v1/auth/session", null), "XSRF-TOKEN");
        String[] h = {"Cookie", "XSRF-TOKEN=" + csrf, "X-XSRF-TOKEN", csrf};
        // Fixed windows: start early in one so the count cannot straddle two.
        long left = 60_000 - System.currentTimeMillis() % 60_000;
        if (left < 8_000) Thread.sleep(left + 50);
        for (int i = 0; i < 12; i++) {
            var r = send("POST", "/api/v1/auth/login", "{\"email\":\"a@b.test\",\"password\":\"wrong\"}", h);
            assertThat(r.statusCode()).isEqualTo(401);
            assertThat(r.body()).contains("INVALID_CREDENTIALS");
        }
        var limited = send("POST", "/api/v1/auth/login", "{\"email\":\"a@b.test\",\"password\":\"right\"}", h);
        assertThat(limited.statusCode()).isEqualTo(429);
        assertThat(limited.headers().firstValue("Retry-After")).isPresent();
        assertThat(limited.body()).contains("RATE_LIMITED");
        assertThat(send("GET", "/api/v1/auth/session", null).statusCode()).isEqualTo(200); // other actions still work
    }

    /** Sends until refused, staying inside one window, and returns how many calls went through. */
    private int untilLimited(int seconds, int max, Callable<HttpResponse<String>> call) throws Exception {
        long left = seconds * 1000L - System.currentTimeMillis() % (seconds * 1000L);
        if (left < 8_000) Thread.sleep(left + 50);
        for (int i = 0; i < max; i++) {
            var r = call.call();
            if (r.statusCode() != 429) continue;
            assertThat(Integer.parseInt(r.headers().firstValue("Retry-After").orElseThrow())).isBetween(1, seconds);
            assertThat(r.body()).contains("RATE_LIMITED").contains("retryAfter");
            return i;
        }
        return max;
    }

    @Test
    void onePersonIsLimitedOnEveryNetwork() throws Exception {
        Browser b = signIn();
        int[] host = {1};
        assertThat(untilLimited(60, 30, () -> send("POST", "/api/v1/submissions/text", "{}", join(b.headers(), "X-Forwarded-For", "198.51.100." + host[0]++)))).isEqualTo(15);
        assertThat(untilLimited(600, 40, () -> send("POST", "/api/v1/family/invitations", "{}", b.headers()))).isEqualTo(20);
        assertThat(untilLimited(300, 40, () -> send("POST", "/api/v1/identity/password", "{}", b.headers()))).isEqualTo(5);
        assertThat(send("GET", "/api/v1/submissions", null, b.headers()).statusCode()).isEqualTo(200); // reading still works
    }

    @Test
    void publicFormsAndThePublicCheckAreLimitedByAddress() throws Exception {
        String csrf = cookie(send("GET", "/api/v1/auth/session", null), "XSRF-TOKEN");
        String[] h = {"Cookie", "XSRF-TOKEN=" + csrf, "X-XSRF-TOKEN", csrf};
        assertThat(untilLimited(60, 20, () -> send("POST", "/api/v1/public/quick-check", "{}", h))).isEqualTo(10);
        assertThat(untilLimited(60, 20, () -> send("POST", "/api/v1/public/questions", "{}", h))).isEqualTo(12);
        assertThat(untilLimited(300, 20, () -> send("POST", "/api/v1/public/identity/forgot-password", "{}", h))).isEqualTo(10);
    }

    @Test
    void aBankIsLimitedByItsKeyNotByItsAddress() throws Exception {
        assertThat(untilLimited(60, 50, () -> send("POST", "/api/trust/v1/checks", "{}"))).isEqualTo(30); // no key at all
        assertThat(untilLimited(60, 700, () -> send("POST", "/api/trust/v1/checks", "{}", "Authorization", "Bearer fiq_one"))).isEqualTo(600);
        assertThat(send("POST", "/api/trust/v1/checks", "{}", "Authorization", "Bearer fiq_two").statusCode()).isEqualTo(200);
    }

    private static String[] join(String[] a, String... b) {
        return java.util.stream.Stream.concat(java.util.Arrays.stream(a), java.util.Arrays.stream(b)).toArray(String[]::new);
    }

    @Test
    void oversizedBodiesStopAtTheDoor() throws Exception {
        Browser b = signIn();
        seen.clear();
        assertThat(send("POST", "/api/v1/submissions/text", "x".repeat(70_000), b.headers()).statusCode()).isEqualTo(413);
        assertThat(seen).isEmpty();
    }
}
