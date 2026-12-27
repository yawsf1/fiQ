package ma.fiq.intelligence.service;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import ma.fiq.common.events.Events;
import ma.fiq.common.events.Outbox;
import ma.fiq.intelligence.model.Dto.*;
import ma.fiq.intelligence.model.Reputation;
import ma.fiq.intelligence.repository.IndicatorRepository;
import org.springframework.stereotype.Service;

/** What is known about a number, link or account. {@link Reputation} holds the formula. */
@Service
public class ReputationService {
    private final IndicatorRepository indicators;
    private final Outbox outbox;

    public ReputationService(IndicatorRepository indicators, Outbox outbox) {
        this.indicators = indicators;
        this.outbox = outbox;
    }

    public Optional<IndicatorResult> find(String type, String value) {
        return indicators.find(type, value);
    }

    public Optional<IndicatorResult> byId(UUID id) {
        return indicators.byId(id);
    }

    public List<IndicatorResult> ofCampaign(UUID campaignId) {
        return indicators.ofCampaign(campaignId);
    }

    /** Tells the other services that what we know about this indicator is different now. */
    public void announce(UUID id) {
        indicators.changed(id)
            .ifPresent(e -> outbox.publish(Events.INDICATOR_CHANGED, e));
    }

    /** Records that one person saw an indicator. Repeats by the same person refresh it without adding weight. */
    public UUID sight(IndicatorRef ref, String reporter, Instant at, boolean demo) {
        var ts = java.sql.Timestamp.from(at);
        UUID id = indicators.save(ref, ts, demo);
        indicators.addSighting(id, reporter, ts);
        return id;
    }
}
