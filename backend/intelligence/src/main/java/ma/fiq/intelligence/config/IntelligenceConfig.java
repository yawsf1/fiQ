package ma.fiq.intelligence.config;

import java.time.Duration;
import ma.fiq.common.client.ServiceClients;
import ma.fiq.common.events.Events;
import ma.fiq.common.events.Messaging;
import ma.fiq.intelligence.service.Embeddings;
import org.springframework.amqp.core.Declarables;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class IntelligenceConfig {
    @Bean
    Embeddings embeddings(ServiceClients clients, @Value("${fiq.embeddings.base-url}") String url, @Value("${fiq.embeddings.api-key}") String key, @Value("${fiq.embeddings.model}") String model) {
        return key.isBlank() || url.isBlank() ? new Embeddings.Local() : new Embeddings.Remote(clients.to("embeddings", url, Duration.ofSeconds(8)), key, model);
    }

    @Bean
    Declarables reportQueue() {
        return Messaging.queue("intelligence.reports", Events.SUBMISSION_ANALYZED);
    }
}
