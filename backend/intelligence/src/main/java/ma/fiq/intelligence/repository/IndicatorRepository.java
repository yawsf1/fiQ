package ma.fiq.intelligence.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import ma.fiq.common.events.Events;
import ma.fiq.common.text.Indicators;
import ma.fiq.intelligence.model.Dto.*;
import ma.fiq.intelligence.model.Reputation;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Phone numbers, links and accounts, and who saw them. */
@Repository
public class IndicatorRepository {
    private final JdbcClient jdbc;

    public IndicatorRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    private static final String SELECT = """
        select i.id, i.type, i.value, i.display, i.status, coalesce(x.weight, 0) as weight, coalesce(x.disputes, 0) as disputes, coalesce(x.people, 0) as people, coalesce(x.reports, 0) as reports
        from indicator i left join lateral (
            select sum(exp(-extract(epoch from now() - s.at) / 3888000.0)) filter (where s.stance = 'CONFIRM') as weight,
                   count(*) filter (where s.stance = 'DISPUTE') as disputes,
                   count(*) filter (where s.stance = 'CONFIRM') as people,
                   sum(s.reports) filter (where s.stance = 'CONFIRM') as reports
            from sighting s where s.indicator_id = i.id) x on true\s""";

    private static IndicatorResult row(ResultSet r, int n) throws SQLException {
        var status = IndicatorStatus.valueOf(r.getString("status"));
        return new IndicatorResult(r.getObject("id", UUID.class), Indicators.Type.valueOf(r.getString("type")), r.getString("display"),
            Reputation.score(r.getDouble("weight"), r.getInt("disputes"), status), r.getInt("reports"), r.getInt("people"), status);
    }

    public Optional<IndicatorResult> find(String type, String value) {
        return jdbc.sql(SELECT + "where i.type = ? and i.value = ?").params(type, value).query(IndicatorRepository::row).optional();
    }

    public Optional<IndicatorResult> byId(UUID id) {
        return jdbc.sql(SELECT + "where i.id = ?").param(id).query(IndicatorRepository::row).optional();
    }

    public List<IndicatorResult> ofCampaign(UUID campaignId) {
        return jdbc.sql(SELECT + "where i.id in (select ri.indicator_id from report_indicator ri join report p on p.id = ri.report_id where p.campaign_id = ? and p.status = 'ACCEPTED') order by people desc limit 12").param(campaignId)
            .query(IndicatorRepository::row).list();
    }

    public Optional<Events.IndicatorChanged> changed(UUID id) {
        return jdbc.sql("select type, value, display from indicator where id = ?").param(id).query((r, n) -> new Events.IndicatorChanged(id, r.getString(1), r.getString(2), r.getString(3))).optional();
    }

    public UUID save(IndicatorRef ref, java.sql.Timestamp ts, boolean demo) {
        return jdbc.sql("""
            insert into indicator(id, type, value, display, first_seen, last_seen, demo) values (?, ?, ?, ?, ?, ?, ?)
            on conflict (type, value) do update set last_seen = greatest(indicator.last_seen, excluded.last_seen), first_seen = least(indicator.first_seen, excluded.first_seen) returning id""")
            .params(UUID.randomUUID(), ref.type(), ref.value(), ref.display(), ts, ts, demo).query(UUID.class).single();
    }

    public void addSighting(UUID indicatorId, String reporter, java.sql.Timestamp ts) {
        jdbc.sql("insert into sighting(indicator_id, reporter, at) values (?, ?, ?) on conflict (indicator_id, reporter) do update set reports = sighting.reports + 1, at = greatest(sighting.at, excluded.at)")
            .params(indicatorId, reporter, ts).update();
    }

    public Optional<Stance> stanceOf(UUID indicatorId, String reporter) {
        return jdbc.sql("select stance from sighting where indicator_id = ? and reporter = ?").params(indicatorId, reporter).query(String.class).optional().map(Stance::valueOf);
    }

    public void confirm(UUID indicatorId, String reporter) {
        jdbc.sql("update sighting set stance = 'CONFIRM' where indicator_id = ? and reporter = ?").params(indicatorId, reporter).update();
    }

    public void setStance(UUID indicatorId, String reporter, Stance stance) {
        jdbc.sql("insert into sighting(indicator_id, reporter, stance) values (?, ?, ?) on conflict (indicator_id, reporter) do update set stance = excluded.stance, at = now()").params(indicatorId, reporter, stance.name()).update();
    }

    public List<UUID> accountsIn(UUID campaignId) {
        return jdbc.sql("select distinct ri.indicator_id from report_indicator ri join report p on p.id = ri.report_id join indicator i on i.id = ri.indicator_id where p.campaign_id = ? and p.status = 'ACCEPTED' and i.type = 'RIB'").param(campaignId).query(UUID.class).list();
    }

    public void forgetSightings(UUID reportId, String reporter) {
        jdbc.sql("""
            delete from sighting s using report_indicator ri where ri.report_id = ? and s.indicator_id = ri.indicator_id and s.reporter = ?
            and not exists (select 1 from report_indicator o join report p on p.id = o.report_id where o.indicator_id = s.indicator_id and p.reporter = s.reporter and p.status = 'ACCEPTED')""").params(reportId, reporter).update();
    }

    public void clear(UUID id) {
        jdbc.sql("update indicator set status = 'CLEARED' where id = ?").param(id).update();
    }

    public int setStatus(UUID id, IndicatorStatus status) {
        return jdbc.sql("update indicator set status = ? where id = ?").params(status.name(), id).update();
    }

    public long count(String like) {
        return jdbc.sql("select count(*) from indicator i where i.value ilike ? or i.display ilike ?").params(like, like).query(Long.class).single();
    }

    public List<IndicatorResult> search(String like, int page) {
        return jdbc.sql(SELECT + "where i.value ilike ? or i.display ilike ? order by people desc, i.last_seen desc limit 20 offset ?").params(like, like, page * 20L).query(IndicatorRepository::row).list();
    }
}
