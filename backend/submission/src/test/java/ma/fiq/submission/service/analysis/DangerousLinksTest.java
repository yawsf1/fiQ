package ma.fiq.submission.service.analysis;



import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.sun.net.httpserver.HttpServer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Supplier;
import ma.fiq.common.cache.JsonCache;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The real client against a local server that answers like Google. */
class DangerousLinksTest {
    private static final String LINK = "pay.amana-colis.xyz/suivi/a.html?id=1";
    private final List<URI> asked = new CopyOnWriteArrayList<>();
    private final JsonCache cache = mock();
    private volatile int status = 200;
    private volatile String body = "{}";
    private volatile long delayMs;
    private HttpServer server;
    private DangerousLinks links;

    @BeforeEach
    void start() throws IOException {
        when(cache.get(anyString(), any(), org.mockito.ArgumentMatchers.<Class<Object>>any(), any())).thenAnswer(i -> i.<Supplier<?>>getArgument(3).get());
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", x -> {
            asked.add(x.getRequestURI());
            try {
                Thread.sleep(delayMs);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            byte[] out = body.getBytes(StandardCharsets.UTF_8);
            x.getResponseHeaders().add("Content-Type", "application/json");
            x.sendResponseHeaders(status, out.length);
            x.getResponseBody().write(out);
            x.close();
        });
        server.start();
        links = links("test-only");
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private DangerousLinks links(String key) {
        return new DangerousLinks("http://127.0.0.1:" + server.getAddress().getPort(), key, Duration.ofMillis(400), cache, new SimpleMeterRegistry());
    }

    private static String listing(String expression, String detail) {
        return "{\"fullHashes\":[{\"fullHash\":\"" + Base64.getEncoder().encodeToString(DangerousLinks.sha256(expression)) + "\",\"fullHashDetails\":[" + detail + "]}],\"cacheDuration\":\"300s\"}";
    }

    @Test
    void aListedSiteIsFoundFromAnyPageOfIt() {
        body = listing("amana-colis.xyz/", "{\"threatType\":\"SOCIAL_ENGINEERING\"}");
        assertThat(links.threat(LINK)).contains("SOCIAL_ENGINEERING");
    }

    @Test
    void googleOnlyReceivesFourBytesOfEachFingerprint() {
        links.threat(LINK);
        String query = asked.getFirst().getRawQuery();
        assertThat(asked.getFirst().toString()).doesNotContain("amana").doesNotContain("test-only");
        for (String p : query.split("&")) {
            if (p.startsWith("hashPrefixes=")) assertThat(Base64.getDecoder().decode(URLDecoder.decode(p.substring(13), StandardCharsets.UTF_8))).hasSize(4);
        }
    }

    @Test
    void anotherSiteWithTheSameFourBytesIsNotAMatch() {
        body = listing("somewhere-else.test/", "{\"threatType\":\"MALWARE\"}");
        assertThat(links.threat(LINK)).isEmpty();
    }

    @Test
    void trialEntriesAndUnknownKindsAreIgnored() {
        body = listing("amana-colis.xyz/", "{\"threatType\":\"SOCIAL_ENGINEERING\",\"attributes\":[\"CANARY\"]},{\"threatType\":\"SOMETHING_NEW\"}");
        assertThat(links.threat(LINK)).isEmpty();
    }

    @Test
    void aRefusalPausesInsteadOfAskingAgain() {
        status = 429;
        assertThat(links.threat(LINK)).isEmpty();
        assertThat(links.threat("other.test")).isEmpty();
        assertThat(asked).hasSize(1);
    }

    @Test
    void aSlowAnswerIsSkipped() {
        delayMs = 1500;
        long start = System.nanoTime();
        assertThat(links.threat(LINK)).isEmpty();
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofMillis(1400));
    }

    @Test
    void withoutAKeyNobodyIsAsked() {
        assertThat(links("").threat(LINK)).isEmpty();
        assertThat(asked).isEmpty();
    }

    /** The example from Google's documentation, plus the forms fiQ's canonical address leaves out. */
    @Test
    void expressionsFollowTheSpecification() {
        assertThat(DangerousLinks.expressions("a.b.com/1/2.html?param=1")).contains("a.b.com/1/2.html?param=1", "a.b.com/1/2.html", "a.b.com/", "a.b.com/1/",
            "b.com/1/2.html?param=1", "b.com/1/2.html", "b.com/", "b.com/1/", "www.a.b.com/");
        assertThat(DangerousLinks.expressions("1.2.3.4/1")).containsExactlyInAnyOrder("1.2.3.4/1", "1.2.3.4/1/", "1.2.3.4/");
    }
}
