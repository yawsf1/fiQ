package ma.fiq.intelligence.listener;

import ma.fiq.common.events.Events;
import ma.fiq.common.events.Inbox;
import ma.fiq.intelligence.service.CampaignService;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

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
