package ma.fiq.trust.config;

import java.time.Duration;
import ma.fiq.common.client.ServiceClient;
import ma.fiq.common.client.ServiceClients;
import ma.fiq.common.events.Events;
import ma.fiq.common.events.Messaging;
import ma.fiq.trust.repository.DemoPayments;
import org.springframework.amqp.core.Declarables;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class TrustConfig {
    @Bean
    ServiceClient accountClient(ServiceClients clients, @Value("${fiq.services.account}") String url) {
        return clients.to("account", url, Duration.ofSeconds(2));
    }

    @Bean
    ServiceClient intelligenceClient(ServiceClients clients, @Value("${fiq.services.intelligence}") String url) {
        return clients.to("intelligence", url, Duration.ofSeconds(2));
    }

    @Bean
    Declarables entitlementQueue() {
        return Messaging.queue("trust.entitlements", Events.ENTITLEMENTS_CHANGED);
    }

    @Bean
    Declarables reputationQueue() {
        return Messaging.queue("trust.reputation", Events.INDICATOR_CHANGED, Events.CAMPAIGN_CHANGED);
    }

    @Bean
    @ConditionalOnProperty(name = "fiq.demo", havingValue = "true")
    ApplicationRunner demoTrust(DemoPayments demo) {
        return args -> demo.create();
    }
}
