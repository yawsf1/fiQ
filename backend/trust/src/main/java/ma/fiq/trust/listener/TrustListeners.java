package ma.fiq.trust.listener;

import ma.fiq.common.cache.JsonCache;
import ma.fiq.common.events.Events;
import ma.fiq.common.events.Inbox;
import ma.fiq.trust.service.Organizations;
import ma.fiq.trust.service.TrustService;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Component
class TrustListeners {
    private final Inbox inbox;
    private final Organizations organizations;
    private final JsonCache cache;
    private final TrustService trust;

    TrustListeners(Inbox inbox, Organizations organizations, JsonCache cache, TrustService trust) {
        this.trust = trust;
        this.inbox = inbox;
        this.organizations = organizations;
        this.cache = cache;
    }

    @RabbitListener(queues = "trust.entitlements")
    void entitlements(Message m) {
        inbox.handle(m, "trust.entitlements", Events.EntitlementsChanged.class, e -> {
            if (e.ownerType().equals("ORG")) organizations.forget(e.ownerId());
        });
    }

    /** Forget first, outside the transaction, so the second look below does not read the old reputation. */
    @RabbitListener(queues = "trust.reputation")
    void reputation(Message m) {
        cache.evict("public:");
        if (inbox.read(m).type().equals(Events.INDICATOR_CHANGED)) inbox.handle(m, "trust.reputation", Events.IndicatorChanged.class, trust::reconsider);
    }
}
