package ma.fiq.common.client;

import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.net.http.HttpClient;
import java.time.Duration;
import ma.fiq.common.security.InternalTokens;
import ma.fiq.common.web.Correlation;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

public class ServiceClients {
    private final RestClient.Builder builder;
    private final InternalTokens tokens;
    private final CircuitBreakerRegistry breakers;
    private final String self;

    public ServiceClients(RestClient.Builder builder, InternalTokens tokens, CircuitBreakerRegistry breakers, String self) {
        this.builder = builder;
        this.tokens = tokens;
        this.breakers = breakers;
        this.self = self;
    }

    public static CircuitBreakerConfig breakerConfig() {
        return CircuitBreakerConfig.custom()
            .slidingWindowSize(20).minimumNumberOfCalls(5).failureRateThreshold(50)
            .waitDurationInOpenState(Duration.ofSeconds(10)).permittedNumberOfCallsInHalfOpenState(2)
            .ignoreExceptions(HttpClientErrorException.class).build();
    }

    public ServiceClient to(String name, String baseUrl, Duration timeout) {
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).connectTimeout(Duration.ofSeconds(2)).build());
        factory.setReadTimeout(timeout);
        RestClient client = builder.clone().baseUrl(baseUrl).requestFactory(factory)
            .requestInterceptor((request, body, execution) -> {
                var h = request.getHeaders();
                h.set(Correlation.HEADER, Correlation.current());
                h.set(HttpHeaders.ACCEPT_LANGUAGE, LocaleContextHolder.getLocale().toLanguageTag());
                if (!h.containsHeader(HttpHeaders.AUTHORIZATION)) h.setBearerAuth(tokens.forService(self));
                return execution.execute(request, body);
            }).build();
        return new ServiceClient(client, breakers.circuitBreaker(name, breakerConfig()));
    }
}
