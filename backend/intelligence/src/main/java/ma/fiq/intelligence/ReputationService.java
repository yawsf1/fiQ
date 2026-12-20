package ma.fiq.intelligence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import ma.fiq.common.events.Events;
import ma.fiq.common.events.Outbox;
import ma.fiq.common.text.Indicators;
import ma.fiq.intelligence.Dto.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * Reputation counts people, not submissions, and fades: each reporter weighs exp(-age/45 days). One report is about
 * 0.28, three about 0.63. Disputes scale the score down; a moderator can clear or confirm an indicator outright.
 */
@Service
public class ReputationService {
    static final String SELECT = """
        select i.id, i.type, i.value, i.display, i.status, coalesce(x.weight, 0) as weight, coalesce(x.disputes, 0) as disputes, coalesce(x.people, 0) as people, coalesce(x.reports, 0) as reports
        from indicator i left join lateral (
            select sum(exp(-extract(epoch from now() - s.at) / 3888000.0)) filter (where s.stance = 'CONFIRM') as weight,
                   count(*) filter (where s.stance = 'DISPUTE') as disputes,
                   count(*) filter (where s.stance = 'CONFIRM') as people,
                   sum(s.reports) filter (where s.stance = 'CONFIRM') as reports
            from sighting s where s.indicator_id = i.id) x on true\s""";
    private final JdbcClient jdbc;
    private final Outbox outbox;

    ReputationService(JdbcClient jdbc, Outbox outbox) {
        this.jdbc = jdbc;
        this.outbox = outbox;
    }

    static double score(double weight, int disputes, IndicatorStatus status) {
        if (status == IndicatorStatus.CLEARED) return 0;
        double s = weight <= 0 ? 0 : (1 - Math.exp(-weight / 3)) * weight / (weight + disputes);
        if (status == IndicatorStatus.CONFIRMED) s = Math.max(s, 0.9);
        return Math.round(s * 100) / 100.0;
    }

    static IndicatorResult row(ResultSet r, int n) throws SQLException {
        var status = IndicatorStatus.valueOf(r.getString("status"));
        return new IndicatorResult(r.getObject("id", UUID.class), Indicators.Type.valueOf(r.getString("type")), r.getString("display"),
            score(r.getDouble("weight"), r.getInt("disputes"), status), r.getInt("reports"), r.getInt("people"), status);
    }

    public Optional<IndicatorResult> find(String type, String value) {
        return jdbc.sql(SELECT + "where i.type = ? and i.value = ?").params(type, value).query(ReputationService::row).optional();
    }

    public Optional<IndicatorResult> byId(UUID id) {
        return jdbc.sql(SELECT + "where i.id = ?").param(id).query(ReputationService::row).optional();
    }

    public List<IndicatorResult> ofCampaign(UUID campaignId) {
        return jdbc.sql(SELECT + "where i.id in (select ri.indicator_id from report_indicator ri join report p on p.id = ri.report_id where p.campaign_id = ? and p.status = 'ACCEPTED') order by people desc limit 12").param(campaignId)
            .query(ReputationService::row).list();
    }

    /** Tells the other services that what we know about this indicator is different now. */
    void announce(UUID id) {
        jdbc.sql("select type, value, display from indicator where id = ?").param(id).query((r, n) -> new Events.IndicatorChanged(id, r.getString(1), r.getString(2), r.getString(3))).optional()
            .ifPresent(e -> outbox.publish(Events.INDICATOR_CHANGED, e));
    }

    /** Records that one person saw an indicator. Repeats by the same person refresh it without adding weight. */
    public UUID sight(IndicatorRef ref, String reporter, Instant at, boolean demo) {
        var ts = java.sql.Timestamp.from(at);
        UUID id = jdbc.sql("""
            insert into indicator(id, type, value, display, first_seen, last_seen, demo) values (?, ?, ?, ?, ?, ?, ?)
            on conflict (type, value) do update set last_seen = greatest(indicator.last_seen, excluded.last_seen), first_seen = least(indicator.first_seen, excluded.first_seen) returning id""")
            .params(UUID.randomUUID(), ref.type(), ref.value(), ref.display(), ts, ts, demo).query(UUID.class).single();
        jdbc.sql("insert into sighting(indicator_id, reporter, at) values (?, ?, ?) on conflict (indicator_id, reporter) do update set reports = sighting.reports + 1, at = greatest(sighting.at, excluded.at)")
            .params(id, reporter, ts).update();
        return id;
    }
}
