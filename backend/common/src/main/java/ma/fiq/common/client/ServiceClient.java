package ma.fiq.common.client;

import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import java.util.function.Function;
import ma.fiq.common.error.ApiException;
import ma.fiq.common.error.ErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

/** Synchronous call to one service: timeouts on the client, a circuit breaker around it, no blind retries. */
public class ServiceClient {
    private static final Logger log = LoggerFactory.getLogger(ServiceClient.class);
    private final RestClient client;
    private final CircuitBreaker breaker;

    ServiceClient(RestClient client, CircuitBreaker breaker) {
        this.client = client;
        this.breaker = breaker;
    }

    /** Fails with SERVICE_UNAVAILABLE when the target is down; 4xx answers pass through to the caller. */
    public <T> T call(Function<RestClient, T> request) {
        try {
            return breaker.executeSupplier(() -> request.apply(client));
        } catch (HttpClientErrorException e) {
            throw e;
        } catch (CallNotPermittedException e) {
            throw new ApiException(ErrorCode.SERVICE_UNAVAILABLE);
        } catch (RuntimeException e) {
            log.warn("Call to {} failed: {}", breaker.getName(), e.getClass().getSimpleName());
            throw new ApiException(ErrorCode.SERVICE_UNAVAILABLE);
        }
    }

    /** For optional data: degrades to the fallback instead of failing the request. */
    public <T> T callOr(T fallback, Function<RestClient, T> request) {
        try {
            T result = call(request);
            return result == null ? fallback : result;
        } catch (RuntimeException e) {
            return fallback;
        }
    }
}
