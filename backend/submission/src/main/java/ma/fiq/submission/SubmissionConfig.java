package ma.fiq.submission;

import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import ma.fiq.common.cache.JsonCache;
import ma.fiq.common.client.ServiceClient;
import ma.fiq.common.client.ServiceClients;
import ma.fiq.common.events.Events;
import ma.fiq.common.events.Inbox;
import ma.fiq.common.events.Messaging;
import ma.fiq.common.events.Outbox;
import ma.fiq.submission.ai.AiOutputParser;
import ma.fiq.submission.ai.AiProvider;
import ma.fiq.submission.ai.AiRouter;
import ma.fiq.submission.ai.OpenAiCompatibleProvider;
import ma.fiq.submission.analysis.Analyzer;
import ma.fiq.submission.analysis.DangerousLinks;
import ma.fiq.submission.analysis.MediaReader;
import ma.fiq.submission.analysis.RiskEngine;
import ma.fiq.submission.analysis.RuleEngine;
import ma.fiq.submission.analysis.SafeUrlInspector;
import ma.fiq.submission.ingest.SubmissionService;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@ConfigurationProperties("fiq.ai")
record AiProperties(boolean enabled, boolean followLinks, Duration timeout, List<Provider> providers, Speech speech) {
    record Provider(String name, String baseUrl, String apiKey, String model) {}

    record Speech(String baseUrl, String apiKey, String model) {}
}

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
    AiRouter aiRouter(AiProperties p, CircuitBreakerRegistry breakers, MeterRegistry metrics, JdbcClient jdbc, JsonCache cache, JsonMapper json) {
        List<AiProvider> providers = new ArrayList<>();
        if (p.enabled()) {
            for (var c : p.providers()) {
                if (c.apiKey() != null && !c.apiKey().isBlank()) providers.add(new OpenAiCompatibleProvider(c.name(), c.baseUrl(), c.apiKey(), c.model(), p.timeout()));
            }
        }
        return new AiRouter(providers, breakers, metrics, jdbc, cache, new AiOutputParser(json));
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

@Component
class SubmissionListeners {
    private final Inbox inbox;
    private final SubmissionService service;
    private final JdbcClient jdbc;
    private final JsonMapper json;
    private final Outbox outbox;

    SubmissionListeners(Inbox inbox, SubmissionService service, JdbcClient jdbc, JsonMapper json, Outbox outbox) {
        this.outbox = outbox;
        this.inbox = inbox;
        this.service = service;
        this.jdbc = jdbc;
        this.json = json;
    }

    /** Idempotent through the submission's own state machine, so no long transaction is held while the model thinks. */
    @RabbitListener(queues = "submission.analysis", concurrency = "3")
    void received(Message m) {
        service.process(json.treeToValue(inbox.read(m).payload(), Events.SubmissionReceived.class).submissionId());
    }

    @RabbitListener(queues = "submission.links")
    void linked(Message m) {
        if (inbox.read(m).type().equals(Events.REPORT_LINKED)) {
            inbox.handle(m, "submission.links", Events.ReportLinked.class, e -> jdbc.sql("update submission set campaign_id = ?, campaign_name = ?, campaign_status = ? where id = ?")
                .params(e.campaignId(), e.campaignName(), e.campaignStatus(), e.submissionId()).update());
        } else {
            inbox.handle(m, "submission.links", Events.CampaignChanged.class, e -> {
                if (e.status().equals("REJECTED")) jdbc.sql("update submission set campaign_id = null, campaign_name = null, campaign_status = null where campaign_id = ?").param(e.campaignId()).update();
                else jdbc.sql("update submission set campaign_name = ?, campaign_status = ? where campaign_id = ?").params(e.name(), e.status(), e.campaignId()).update();
                if (e.status().equals("VERIFIED")) {
                    List<UUID> owners = jdbc.sql("select distinct user_id from submission where campaign_id = ?").param(e.campaignId()).query(UUID.class).list();
                    outbox.publish(Events.REPORTERS_ALERTED, new Events.CampaignVerified(e.campaignId(), e.name(), owners));
                }
            });
        }
    }

    @RabbitListener(queues = "submission.entitlements")
    void entitlements(Message m) {
        inbox.handle(m, "submission.entitlements", Events.EntitlementsChanged.class, e -> {
            if (e.ownerType().equals("USER")) service.dropEntitlements(e.ownerId());
        });
    }
}
