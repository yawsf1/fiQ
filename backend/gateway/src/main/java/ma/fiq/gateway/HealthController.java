package ma.fiq.gateway;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

/** Live status of every service for the administration page. */
@RestController
class HealthController {
    record ServiceHealth(String service, String status, long latencyMs) {}

    private final Map<String, String> services;
    private final RestClient client;

    HealthController(@Value("${fiq.services.identity}") String identity, @Value("${fiq.services.account}") String account, @Value("${fiq.services.submission}") String submission,
                     @Value("${fiq.services.intelligence}") String intelligence, @Value("${fiq.services.trust}") String trust, @Value("${fiq.services.protection}") String protection) {
        this.services = Map.of("identity", identity, "account", account, "submission", submission, "intelligence", intelligence, "trust", trust, "protection", protection);
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).connectTimeout(Duration.ofSeconds(1)).build());
        factory.setReadTimeout(Duration.ofSeconds(4));
        this.client = RestClient.builder().requestFactory(factory).build();
    }

    @GetMapping("/api/v1/admin/services")
    List<ServiceHealth> services() throws InterruptedException {
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Callable<ServiceHealth>> checks = services.entrySet().stream().<Callable<ServiceHealth>>map(e -> () -> {
                long start = System.nanoTime();
                String status;
                try {
                    JsonNode body = client.get().uri(e.getValue() + "/actuator/health").retrieve().body(JsonNode.class);
                    status = body == null ? "DOWN" : body.path("status").asString("DOWN");
                } catch (RuntimeException x) {
                    status = "DOWN";
                }
                return new ServiceHealth(e.getKey(), status, (System.nanoTime() - start) / 1_000_000);
            }).toList();
            return pool.invokeAll(checks).stream().map(Future::resultNow).sorted((a, b) -> a.service().compareTo(b.service())).toList();
        }
    }
}
