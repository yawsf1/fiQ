package ma.fiq.submission.config;



import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("fiq.ai")
record AiProperties(boolean enabled, boolean followLinks, Duration timeout, List<Provider> providers, Speech speech) {
    record Provider(String name, String baseUrl, String apiKey, String model) {}

    record Speech(String baseUrl, String apiKey, String model) {}
}
