package ma.fiq.submission.service.analysis;



import io.micrometer.core.instrument.MeterRegistry;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import ma.fiq.common.cache.JsonCache;
import ma.fiq.common.security.Hashes;
import ma.fiq.common.text.Indicators;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

/**
 * Looks links up in Google Safe Browsing (v5, hashes.search). Google receives four bytes of each fingerprint and
 * returns every full fingerprint that starts with them; the comparison happens here, so it never learns the link.
 * Optional: without a key, or when Google is slow or refuses, the analysis continues as if nothing had been asked.
 * "Not listed" is never evidence of safety and is not reported.
 */
public class DangerousLinks {
    private static final Logger log = LoggerFactory.getLogger(DangerousLinks.class);
    private static final Set<String> THREATS = Set.of("MALWARE", "SOCIAL_ENGINEERING", "UNWANTED_SOFTWARE", "POTENTIALLY_HARMFUL_APPLICATION");
    /** The usual lifetime Google gives its own answers. */
    private static final Duration CACHE = Duration.ofMinutes(5);

    private final JsonCache cache;
    private final MeterRegistry metrics;
    private final RestClient http;
    private volatile long pausedUntil;

    /** @param threat empty when the link is not listed */
    public record Answer(String threat) {}
    public record Response(List<FullHash> fullHashes) {}
    public record FullHash(String fullHash, List<Detail> fullHashDetails) {}
    public record Detail(String threatType, List<String> attributes) {}

    public DangerousLinks(String baseUrl, String apiKey, Duration timeout, JsonCache cache, MeterRegistry metrics) {
        this.cache = cache;
        this.metrics = metrics;
        if (apiKey == null || apiKey.isBlank()) {
            this.http = null;
            log.info("No Safe Browsing key: links are judged without Google's list");
            return;
        }
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(timeout).build());
        factory.setReadTimeout(timeout);
        // The key travels as a header, so it cannot end up in a logged address.
        this.http = RestClient.builder().baseUrl(baseUrl).requestFactory(factory).defaultHeader("X-Goog-Api-Key", apiKey).build();
    }

    /** @return the kind of danger Google lists for this canonical address, if any */
    public Optional<String> threat(String canonicalUrl) {
        if (http == null) return Optional.empty();
        Answer a = cache.get("public:links:" + Hashes.sha256(canonicalUrl), CACHE, Answer.class, () -> ask(canonicalUrl));
        return a == null || a.threat().isEmpty() ? Optional.empty() : Optional.of(a.threat());
    }

    private Answer ask(String canonicalUrl) {
        if (pausedUntil > System.currentTimeMillis()) return skipped("PAUSED");
        try {
            Set<String> full = expressions(canonicalUrl).stream().map(e -> Base64.getEncoder().encodeToString(sha256(e))).collect(Collectors.toSet());
            String query = full.stream().map(h -> Base64.getEncoder().encodeToString(Arrays.copyOf(Base64.getDecoder().decode(h), 4))).distinct()
                .map(p -> "hashPrefixes=" + URLEncoder.encode(p, StandardCharsets.UTF_8)).collect(Collectors.joining("&"));
            Response r = http.get().uri(b -> URI.create(b.path("/v5/hashes:search").build() + "?alt=json&" + query)).retrieve().body(Response.class);
            String threat = r == null || r.fullHashes() == null ? "" : r.fullHashes().stream().filter(h -> full.contains(h.fullHash()) && h.fullHashDetails() != null)
                .flatMap(h -> h.fullHashDetails().stream())
                // Entries with attributes are trials or only concern frames; Google asks clients to ignore what they do not know.
                .filter(d -> d.threatType() != null && THREATS.contains(d.threatType()) && (d.attributes() == null || d.attributes().isEmpty()))
                .map(Detail::threatType).findFirst().orElse("");
            metrics.counter("fiq.links", "outcome", threat.isEmpty() ? "NOT_LISTED" : "LISTED").increment();
            return new Answer(threat);
        } catch (HttpClientErrorException.TooManyRequests e) {
            pause(Duration.ofMinutes(5));
            return skipped("RATE_LIMITED");
        } catch (HttpClientErrorException e) {
            pause(Duration.ofMinutes(5)); // a refused key does not get better by asking again
            return skipped("REFUSED_" + e.getStatusCode().value());
        } catch (RuntimeException e) {
            pause(Duration.ofSeconds(30));
            return skipped(e.getClass().getSimpleName());
        }
    }

    private void pause(Duration d) {
        pausedUntil = System.currentTimeMillis() + d.toMillis();
    }

    private Answer skipped(String why) {
        metrics.counter("fiq.links", "outcome", "SKIPPED").increment();
        if (!why.equals("PAUSED")) log.warn("Safe Browsing skipped: {}", why);
        return null;
    }

    /** Every host suffix combined with every path prefix under which Google may have listed the address. */
    public static Set<String> expressions(String canonicalUrl) {
        String url = canonicalUrl.replaceFirst("#.*$", "");
        int q = url.indexOf('?');
        String query = q < 0 ? "" : url.substring(q);
        String address = q < 0 ? url : url.substring(0, q);
        int slash = address.indexOf('/');
        String host = slash < 0 ? address : address.substring(0, slash);
        String path = slash < 0 ? "/" : address.substring(slash).replaceAll("/{2,}", "/");

        Set<String> hosts = new LinkedHashSet<>(List.of(host));
        String base = Indicators.registrable(host);
        if (!host.matches("[\\d.]+")) {
            hosts.add("www." + host); // the canonical form drops it
            for (String h = host; h.length() > base.length(); h = h.substring(h.indexOf('.') + 1)) if (h.chars().filter(c -> c == '.').count() < 5) hosts.add(h);
            hosts.add(base);
        }
        Set<String> paths = new LinkedHashSet<>();
        if (!query.isEmpty()) paths.add(path + query);
        paths.add(path);
        if (!path.endsWith("/")) paths.add(path + "/"); // the canonical form drops a closing slash
        for (int at = 0, n = 0; at >= 0 && n < 4; at = path.indexOf('/', at + 1), n++) paths.add(path.substring(0, at + 1));
        Set<String> out = new LinkedHashSet<>();
        for (String h : hosts) for (String p : paths) out.add(h + p);
        return out;
    }

    public static byte[] sha256(String s) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
