package ma.fiq.submission.config;

import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import ma.fiq.common.cache.JsonCache;
import ma.fiq.common.client.ServiceClient;
import ma.fiq.common.client.ServiceClients;
import ma.fiq.common.events.Events;
import ma.fiq.common.events.Messaging;
import ma.fiq.submission.repository.AiCallRepository;
import ma.fiq.submission.service.ai.AiOutputParser;
import ma.fiq.submission.service.ai.AiProvider;
import ma.fiq.submission.service.ai.AiRouter;
import ma.fiq.submission.service.ai.OpenAiCompatibleProvider;
import ma.fiq.submission.service.analysis.Analyzer;
import ma.fiq.submission.service.analysis.DangerousLinks;
import ma.fiq.submission.service.analysis.MediaReader;
import ma.fiq.submission.service.analysis.RiskEngine;
import ma.fiq.submission.service.analysis.RuleEngine;
import ma.fiq.submission.service.analysis.SafeUrlInspector;
import org.springframework.amqp.core.Declarables;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(AiProperties.class)
class SubmissionConfig {
    @Bean
    ServiceClient accountClient(ServiceClients clients, @Value("${fiq.services.account}") String url) {
        return clients.to("account", url, Duration.ofSeconds(2));
    }

    @Bean
    ServiceClient intelligenceClient(ServiceClients clients, @Value("${fiq.services.intelligence}") String url) {
        return clients.to("intelligence", url, Duration.ofSeconds(3));
    }

    /** List order is priority order. A provider without a key simply does not exist. */
    @Bean
    AiRouter aiRouter(AiProperties p, CircuitBreakerRegistry breakers, MeterRegistry metrics, AiCallRepository calls, JsonCache cache, JsonMapper json) {
        List<AiProvider> providers = new ArrayList<>();
        if (p.enabled()) {
            for (var c : p.providers()) {
                if (c.apiKey() != null && !c.apiKey().isBlank()) providers.add(new OpenAiCompatibleProvider(c.name(), c.baseUrl(), c.apiKey(), c.model(), p.timeout()));
            }
        }
        return new AiRouter(providers, breakers, metrics, calls, cache, new AiOutputParser(json));
    }

    @Bean
    MediaReader mediaReader(AiProperties p) {
        return new MediaReader(p.speech().baseUrl(), p.enabled() ? p.speech().apiKey() : null, p.speech().model());
    }

    @Bean
    DangerousLinks dangerousLinks(@Value("${fiq.safe-browsing.base-url}") String url, @Value("${fiq.safe-browsing.api-key}") String key, @Value("${fiq.safe-browsing.timeout}") Duration timeout, JsonCache cache, MeterRegistry metrics) {
        return new DangerousLinks(url, key, timeout, cache, metrics);
    }

    @Bean
    Analyzer analyzer(AiRouter ai, AiProperties p, DangerousLinks dangerous, ServiceClient intelligenceClient, @Value("${fiq.pepper}") String pepper) {
        return new Analyzer(new RuleEngine(), new RiskEngine(), ai, p.followLinks() ? new SafeUrlInspector() : null, dangerous, intelligenceClient, pepper);
    }

    @Bean
    Declarables analysisQueue() {
        return Messaging.queue("submission.analysis", Events.SUBMISSION_RECEIVED);
    }

    @Bean
    Declarables linkQueue() {
        return Messaging.queue("submission.links", Events.REPORT_LINKED, Events.CAMPAIGN_CHANGED);
    }

    @Bean
    Declarables entitlementQueue() {
        return Messaging.queue("submission.entitlements", Events.ENTITLEMENTS_CHANGED);
    }
}
