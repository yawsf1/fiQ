package ma.fiq.intelligence;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import ma.fiq.common.Region;
import ma.fiq.common.cache.JsonCache;
import ma.fiq.common.error.ApiException;
import ma.fiq.common.error.ErrorCode;
import ma.fiq.common.events.Events;
import ma.fiq.common.events.Outbox;
import ma.fiq.common.security.Actor;
import ma.fiq.common.text.Categories;
import ma.fiq.common.text.Indicators;
import ma.fiq.common.web.PageResult;
import ma.fiq.intelligence.Dto.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Community stances and the human decisions that follow. Every decision is written to history with its author. */
@Service
public class ModerationService {
    private final JdbcClient jdbc;
    private final ReputationService reputation;
    private final CampaignService campaigns;
    private final Outbox outbox;
    private final JsonCache cache;
    private final String pepper;

    ModerationService(JdbcClient jdbc, ReputationService reputation, CampaignService campaigns, Outbox outbox, JsonCache cache, @Value("${fiq.pepper}") String pepper) {
        this.jdbc = jdbc;
        this.reputation = reputation;
        this.campaigns = campaigns;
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
        Stance mine = known == null ? null : jdbc.sql("select stance from sighting where indicator_id = ? and reporter = ?").params(known.id(), campaigns.pseudonym(a.id())).query(String.class).optional().map(Stance::valueOf).orElse(null);
        return new IndicatorLookup(type, i.display(), known, mine);
    }

    @Transactional
    public IndicatorLookup report(Actor a, IndicatorReportRequest r) {
        var i = normalize(r.type(), r.value());
        UUID id = reputation.sight(new IndicatorRef(i.type().name(), i.value(), i.display()), campaigns.pseudonym(a.id()), Instant.now(), false);
        jdbc.sql("update sighting set stance = 'CONFIRM' where indicator_id = ? and reporter = ?").params(id, campaigns.pseudonym(a.id())).update();
        reputation.announce(id);
        return lookup(a, r.type(), r.value());
    }

    @Transactional
    public IndicatorResult stance(Actor a, UUID id, StanceRequest r) {
        reputation.byId(id).orElseThrow(ApiException::notFound);
        boolean dispute = r.stance() == Stance.DISPUTE;
        if (dispute && (r.reason() == null || r.reason().isBlank())) throw ApiException.field("reason", "REQUIRED", "validation.required", java.util.Map.of());
        jdbc.sql("insert into sighting(indicator_id, reporter, stance) values (?, ?, ?) on conflict (indicator_id, reporter) do update set stance = excluded.stance, at = now()").params(id, campaigns.pseudonym(a.id()), r.stance().name()).update();
        if (dispute) {
            jdbc.sql("insert into dispute(id, indicator_id, user_id, reason) values (?, ?, ?, ?) on conflict (indicator_id, user_id) where status = 'OPEN' do update set reason = excluded.reason").params(UUID.randomUUID(), id, a.id(), r.reason().strip()).update();
        } else {
            jdbc.sql("update dispute set status = 'REJECTED', resolved_at = now() where indicator_id = ? and user_id = ? and status = 'OPEN'").params(id, a.id()).update();
        }
        reputation.announce(id);
        return reputation.byId(id).orElseThrow();
    }

    public Queue queue() {
        return jdbc.sql("select (select count(*) from campaign where status = 'CANDIDATE'), (select count(*) from dispute where status = 'OPEN'), (select count(*) from report where created_at > now() - interval '24 hours')")
            .query((r, n) -> new Queue(r.getInt(1), r.getInt(2), r.getInt(3))).single();
    }

    @Transactional
    public void decide(Actor a, UUID id, CampaignStatus to, String note) {
        CampaignStatus from = jdbc.sql("select status from campaign where id = ? for update").param(id).query(String.class).optional().map(CampaignStatus::valueOf).orElseThrow(ApiException::notFound);
        if (from == to) throw new ApiException(ErrorCode.INVALID_STATE);
        jdbc.sql("update campaign set status = ? where id = ?").params(to.name(), id).update();
        // The moderator read these reports: from now on they count as sure. Later ones linked by meaning do not.
        if (to == CampaignStatus.VERIFIED) jdbc.sql("update report set linked_by = 'MODERATOR' where campaign_id = ? and linked_by = 'MEANING' and status = 'ACCEPTED'").param(id).update();
        campaigns.history("CAMPAIGN", id, to == CampaignStatus.CANDIDATE ? "REOPENED" : to.name(), a.name(), note);
        announce(id);
        // The campaign's accounts changed standing with it; banks that already paid them need to know.
        jdbc.sql("select distinct ri.indicator_id from report_indicator ri join report p on p.id = ri.report_id join indicator i on i.id = ri.indicator_id where p.campaign_id = ? and p.status = 'ACCEPTED' and i.type = 'RIB'").param(id).query(UUID.class).list().forEach(reputation::announce);
    }

    @Transactional
    public void edit(Actor a, UUID id, CampaignEditRequest r) {
        if (jdbc.sql("update campaign set name = ?, description = ?, category = ? where id = ?").params(r.name().strip(), r.description(), r.category().name(), id).update() == 0) throw ApiException.notFound();
        campaigns.history("CAMPAIGN", id, "EDITED", a.name(), r.name());
        announce(id);
    }

    private void announce(UUID id) {
        jdbc.sql("select name, category, status from campaign where id = ?").param(id)
            .query((r, n) -> new Events.CampaignChanged(id, r.getString(1), r.getString(2), r.getString(3))).optional().ifPresent(e -> outbox.publish(Events.CAMPAIGN_CHANGED, e));
        cache.evict("public:");
    }

    public PageResult<ReportItem> reports(UUID campaignId, boolean unlinked, int page) {
        String where = " from report r left join campaign c on c.id = r.campaign_id where (cast(:c as uuid) is null or r.campaign_id = :c) and (not :u or r.campaign_id is null)";
        long total = jdbc.sql("select count(*)" + where).param("c", campaignId).param("u", unlinked).query(Long.class).single();
        var items = jdbc.sql("select r.*, c.name as campaign_name" + where + " order by r.created_at desc limit 20 offset :o").param("c", campaignId).param("u", unlinked).param("o", page * 20L)
            .query((r, n) -> {
                String region = r.getString("region");
                return new ReportItem(r.getObject("id", UUID.class), r.getString("text"), r.getString("language"), Categories.valueOf(r.getString("category")), r.getString("risk"), r.getDouble("score"), region == null ? null : Region.valueOf(region),
                    r.getObject("campaign_id", UUID.class), r.getString("campaign_name"), (Double) r.getObject("similarity"), r.getString("status"), r.getBoolean("demo"), r.getTimestamp("created_at").toInstant(), r.getString("scam"), r.getString("linked_by"));
            }).list();
        return new PageResult<>(items, total, page, 20);
    }

    /** A rejected report stops counting everywhere, including in the reputation of what it mentioned. */
    @Transactional
    public void rejectReport(Actor a, UUID id, String note) {
        record R(UUID campaign, String reporter) {}
        R r = jdbc.sql("update report set status = 'REJECTED' where id = ? and status = 'ACCEPTED' returning campaign_id, reporter").param(id).query((x, n) -> new R(x.getObject(1, UUID.class), x.getString(2))).optional().orElseThrow(() -> new ApiException(ErrorCode.INVALID_STATE));
        jdbc.sql("""
            delete from sighting s using report_indicator ri where ri.report_id = ? and s.indicator_id = ri.indicator_id and s.reporter = ?
            and not exists (select 1 from report_indicator o join report p on p.id = o.report_id where o.indicator_id = s.indicator_id and p.reporter = s.reporter and p.status = 'ACCEPTED')""").params(id, r.reporter).update();
        if (r.campaign != null) campaigns.refresh(r.campaign);
        campaigns.history("REPORT", id, "REJECTED", a.name(), note);
        cache.evict("public:");
    }

    public List<DisputeItem> disputes() {
        record D(UUID id, UUID indicator, String reason, boolean demo, Instant at) {}
        return jdbc.sql("select id, indicator_id, reason, demo, created_at from dispute where status = 'OPEN' order by created_at limit 50")
            .query((r, n) -> new D(r.getObject(1, UUID.class), r.getObject(2, UUID.class), r.getString(3), r.getBoolean(4), r.getTimestamp(5).toInstant())).list().stream()
            .map(d -> new DisputeItem(d.id, reputation.byId(d.indicator).orElseThrow(), d.reason, d.demo, d.at)).toList();
    }

    @Transactional
    public void resolve(Actor a, UUID disputeId, boolean accept, String note) {
        record D(UUID indicator, UUID user) {}
        D d = jdbc.sql("update dispute set status = ?, resolved_at = now() where id = ? and status = 'OPEN' returning indicator_id, user_id").params(accept ? "ACCEPTED" : "REJECTED", disputeId)
            .query((r, n) -> new D(r.getObject(1, UUID.class), r.getObject(2, UUID.class))).optional().orElseThrow(() -> new ApiException(ErrorCode.INVALID_STATE));
        if (accept) jdbc.sql("update indicator set status = 'CLEARED' where id = ?").param(d.indicator).update();
        campaigns.history("INDICATOR", d.indicator, accept ? "CLEARED" : "DISPUTE_REJECTED", a.name(), note);
        reputation.announce(d.indicator);
        outbox.publish(Events.NOTIFY, new Events.Notify(d.user, null, null, accept ? "dispute-accepted" : "dispute-rejected", "CAMPAIGN", java.util.Map.of("indicator", reputation.byId(d.indicator).map(IndicatorResult::display).orElse("")), "/check"));
    }

    @Transactional
    public void setIndicator(Actor a, UUID id, IndicatorStatus status, String note) {
        if (jdbc.sql("update indicator set status = ? where id = ?").params(status.name(), id).update() == 0) throw ApiException.notFound();
        campaigns.history("INDICATOR", id, status.name(), a.name(), note);
        reputation.announce(id);
    }

    public PageResult<IndicatorResult> indicators(String q, int page) {
        String like = "%" + q.replace("[.]", ".").replace("%", "") + "%";
        long total = jdbc.sql("select count(*) from indicator i where i.value ilike ? or i.display ilike ?").params(like, like).query(Long.class).single();
        var items = jdbc.sql(ReputationService.SELECT + "where i.value ilike ? or i.display ilike ? order by people desc, i.last_seen desc limit 20 offset ?").params(like, like, page * 20L).query(ReputationService::row).list();
        return new PageResult<>(items, total, page, 20);
    }
}
