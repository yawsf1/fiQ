package ma.fiq.intelligence;

import java.time.Duration;
import ma.fiq.common.client.ServiceClients;
import ma.fiq.common.events.Events;
import ma.fiq.common.events.Inbox;
import ma.fiq.common.events.Messaging;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.stereotype.Component;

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

@Component
class IntelligenceListeners {
    private final Inbox inbox;
    private final CampaignService campaigns;

    IntelligenceListeners(Inbox inbox, CampaignService campaigns) {
        this.inbox = inbox;
        this.campaigns = campaigns;
    }

    @RabbitListener(queues = "intelligence.reports")
    void analyzed(Message m) {
        inbox.handle(m, "intelligence.reports", Events.SubmissionAnalyzed.class, campaigns::ingest);
    }
}
