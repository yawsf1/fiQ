package ma.fiq.submission.listener;



import ma.fiq.common.events.Events;
import ma.fiq.common.events.Inbox;
import ma.fiq.submission.service.SubmissionService;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
class SubmissionListeners {
    private final Inbox inbox;
    private final SubmissionService service;
    private final JsonMapper json;

    SubmissionListeners(Inbox inbox, SubmissionService service, JsonMapper json) {
        this.inbox = inbox;
        this.service = service;
        this.json = json;
    }

    /** Idempotent through the submission's own state machine, so no long transaction is held while the model thinks. */
    @RabbitListener(queues = "submission.analysis", concurrency = "3")
    void received(Message m) {
        service.process(json.treeToValue(inbox.read(m).payload(), Events.SubmissionReceived.class).submissionId());
    }

    @RabbitListener(queues = "submission.links")
    void linked(Message m) {
        if (inbox.read(m).type().equals(Events.REPORT_LINKED)) inbox.handle(m, "submission.links", Events.ReportLinked.class, service::onLinked);
        else inbox.handle(m, "submission.links", Events.CampaignChanged.class, service::onCampaignChanged);
    }

    @RabbitListener(queues = "submission.entitlements")
    void entitlements(Message m) {
        inbox.handle(m, "submission.entitlements", Events.EntitlementsChanged.class, e -> {
            if (e.ownerType().equals("USER")) service.dropEntitlements(e.ownerId());
        });
    }
}
