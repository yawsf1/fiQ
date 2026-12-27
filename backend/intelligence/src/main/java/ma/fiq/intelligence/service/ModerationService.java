package ma.fiq.intelligence.service;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import ma.fiq.common.cache.JsonCache;
import ma.fiq.common.error.ApiException;
import ma.fiq.common.error.ErrorCode;
import ma.fiq.common.events.Events;
import ma.fiq.common.events.Outbox;
import ma.fiq.common.security.Actor;
import ma.fiq.common.text.Indicators;
import ma.fiq.common.web.PageResult;
import ma.fiq.intelligence.model.Dto.*;
import ma.fiq.intelligence.repository.CampaignRepository;
import ma.fiq.intelligence.repository.DisputeRepository;
import ma.fiq.intelligence.repository.HistoryRepository;
import ma.fiq.intelligence.repository.IndicatorRepository;
import ma.fiq.intelligence.repository.ReportRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Community stances and the human decisions that follow. Every decision is written to history with its author. */
@Service
public class ModerationService {
    private final IndicatorRepository indicators;
    private final DisputeRepository disputes;
    private final CampaignRepository campaigns;
    private final ReportRepository reports;
    private final ReputationService reputation;
    private final CampaignService campaignService;
    private final HistoryRepository history;
    private final Outbox outbox;
    private final JsonCache cache;
    private final String pepper;

    public ModerationService(IndicatorRepository indicators, DisputeRepository disputes, CampaignRepository campaigns, ReportRepository reports, ReputationService reputation, CampaignService campaignService, HistoryRepository history, Outbox outbox, JsonCache cache, @Value("${fiq.pepper}") String pepper) {
        this.indicators = indicators;
        this.disputes = disputes;
        this.campaigns = campaigns;
        this.reports = reports;
        this.reputation = reputation;
        this.campaignService = campaignService;
        this.history = history;
        this.outbox = outbox;
        this.cache = cache;
        this.pepper = pepper;
    }

    private Indicators.Indicator normalize(Indicators.Type type, String value) {
        return Indicators.normalize(type, value, pepper).orElseThrow(() -> ApiException.field("value", "INVALID", "validation.invalid", java.util.Map.of()));
    }

    public IndicatorLookup lookup(Actor a, Indicators.Type type, String value) {
        var i = normalize(type, value);
        var known = reputation.find(type.name(), i.value()).orElse(null);
        Stance mine = known == null ? null : indicators.stanceOf(known.id(), campaignService.pseudonym(a.id())).orElse(null);
        return new IndicatorLookup(type, i.display(), known, mine);
    }

    @Transactional
    public IndicatorLookup report(Actor a, IndicatorReportRequest r) {
        var i = normalize(r.type(), r.value());
        UUID id = reputation.sight(new IndicatorRef(i.type().name(), i.value(), i.display()), campaignService.pseudonym(a.id()), Instant.now(), false);
        indicators.confirm(id, campaignService.pseudonym(a.id()));
        reputation.announce(id);
        return lookup(a, r.type(), r.value());
    }

    @Transactional
    public IndicatorResult stance(Actor a, UUID id, StanceRequest r) {
        reputation.byId(id).orElseThrow(ApiException::notFound);
        boolean dispute = r.stance() == Stance.DISPUTE;
        if (dispute && (r.reason() == null || r.reason().isBlank())) throw ApiException.field("reason", "REQUIRED", "validation.required", java.util.Map.of());
        indicators.setStance(id, campaignService.pseudonym(a.id()), r.stance());
        if (dispute) {
            disputes.open(id, a.id(), r.reason().strip());
        } else {
            disputes.withdraw(id, a.id());
        }
        reputation.announce(id);
        return reputation.byId(id).orElseThrow();
    }

    public Queue queue() {
        return campaigns.queue();
    }

    @Transactional
    public void decide(Actor a, UUID id, CampaignStatus to, String note) {
        CampaignStatus from = campaigns.lockStatus(id).orElseThrow(ApiException::notFound);
        if (from == to) throw new ApiException(ErrorCode.INVALID_STATE);
        campaigns.setStatus(id, to);
        // The moderator read these reports: from now on they count as sure. Later ones linked by meaning do not.
        if (to == CampaignStatus.VERIFIED) reports.confirmLinks(id);
        history.add("CAMPAIGN", id, to == CampaignStatus.CANDIDATE ? "REOPENED" : to.name(), a.name(), note);
        announce(id);
        // The campaign's accounts changed standing with it; banks that already paid them need to know.
        indicators.accountsIn(id).forEach(reputation::announce);
    }

    @Transactional
    public void edit(Actor a, UUID id, CampaignEditRequest r) {
        if (campaigns.edit(id, r) == 0) throw ApiException.notFound();
        history.add("CAMPAIGN", id, "EDITED", a.name(), r.name());
        announce(id);
    }

    private void announce(UUID id) {
        campaigns.changed(id).ifPresent(e -> outbox.publish(Events.CAMPAIGN_CHANGED, e));
        cache.evict("public:");
    }

    public PageResult<ReportItem> reports(UUID campaignId, boolean unlinked, int page) {
        long total = reports.count(campaignId, unlinked);
        var items = reports.page(campaignId, unlinked, page);
        return new PageResult<>(items, total, page, 20);
    }

    /** A rejected report stops counting everywhere, including in the reputation of what it mentioned. */
    @Transactional
    public void rejectReport(Actor a, UUID id, String note) {
        ReportRepository.Rejected r = reports.reject(id).orElseThrow(() -> new ApiException(ErrorCode.INVALID_STATE));
        indicators.forgetSightings(id, r.reporter());
        if (r.campaign() != null) campaigns.refresh(r.campaign());
        history.add("REPORT", id, "REJECTED", a.name(), note);
        cache.evict("public:");
    }

    public List<DisputeItem> disputes() {
        return disputes.pending().stream()
            .map(d -> new DisputeItem(d.id(), reputation.byId(d.indicator()).orElseThrow(), d.reason(), d.demo(), d.at())).toList();
    }

    @Transactional
    public void resolve(Actor a, UUID disputeId, boolean accept, String note) {
        DisputeRepository.Resolved d = disputes.resolve(disputeId, accept).orElseThrow(() -> new ApiException(ErrorCode.INVALID_STATE));
        if (accept) indicators.clear(d.indicator());
        history.add("INDICATOR", d.indicator(), accept ? "CLEARED" : "DISPUTE_REJECTED", a.name(), note);
        reputation.announce(d.indicator());
        outbox.publish(Events.NOTIFY, new Events.Notify(d.user(), null, null, accept ? "dispute-accepted" : "dispute-rejected", "CAMPAIGN", java.util.Map.of("indicator", reputation.byId(d.indicator()).map(IndicatorResult::display).orElse("")), "/check"));
    }

    @Transactional
    public void setIndicator(Actor a, UUID id, IndicatorStatus status, String note) {
        if (indicators.setStatus(id, status) == 0) throw ApiException.notFound();
        history.add("INDICATOR", id, status.name(), a.name(), note);
        reputation.announce(id);
    }

    public PageResult<IndicatorResult> indicators(String q, int page) {
        String like = "%" + q.replace("[.]", ".").replace("%", "") + "%";
        long total = indicators.count(like);
        var items = indicators.search(like, page);
        return new PageResult<>(items, total, page, 20);
    }
}
