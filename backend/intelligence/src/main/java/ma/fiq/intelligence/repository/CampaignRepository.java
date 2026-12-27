package ma.fiq.intelligence.repository;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import ma.fiq.common.events.Events;
import ma.fiq.intelligence.model.Candidate;
import ma.fiq.intelligence.model.Dto.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class CampaignRepository {
    private final JdbcClient jdbc;

    public CampaignRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Recomputes aggregates from reports, so they can never drift. Confidence grows with independent people and agreement. */
    public void refresh(UUID id) {
        jdbc.sql("""
            update campaign c set report_count = x.reports, reporter_count = x.people, first_seen = x.first, last_seen = x.last,
                confidence = round(((1 - exp(-x.people / 6.0)) * (0.5 + 0.5 * coalesce(x.agreement, 0.8)))::numeric, 2),
                scam = case when 2 * x.telling >= x.reports then x.scam end
            from (select count(*) as reports, count(distinct reporter) as people, min(created_at) as first, max(created_at) as last, avg(similarity) as agreement, mode() within group (order by scam) as scam,
                         (select count(*) from report s where s.campaign_id = ? and s.status = 'ACCEPTED' and s.scam is not null group by s.scam order by 1 desc limit 1) as telling
                  from report where campaign_id = ? and status = 'ACCEPTED') x
            where c.id = ? and x.reports > 0""").params(id, id, id).update();
    }

    public Optional<Candidate> sameScam(String vector, String model, String scam, int days) {
        return jdbc.sql("""
            select c.id, c.name, c.status, c.category, c.report_count, coalesce((select max(1 - (r.embedding <=> cast(:v as public.vector))) from report r where r.campaign_id = c.id and r.status = 'ACCEPTED' and r.embedding_model = :m), 0)
            from campaign c where c.scam = :s and c.status <> 'REJECTED' and c.last_seen > now() - make_interval(days => :d)
            order by (select count(*) from report r where r.campaign_id = c.id and r.status = 'ACCEPTED' and r.created_at > now() - make_interval(days => :d)) desc, c.last_seen desc limit 1""")
            .param("v", vector).param("m", model).param("s", scam).param("d", days)
            .query((r, n) -> new Candidate(r.getObject(1, UUID.class), r.getString(2), CampaignStatus.valueOf(r.getString(3)), r.getString(4), r.getInt(5), r.getDouble(6), 0, true)).optional();
    }

    public List<Candidate> among(Set<UUID> ids) {
        return jdbc.sql("select id, name, status, category, report_count from campaign where status <> 'REJECTED' and id in (:ids)").param("ids", ids)
            .query((r, n) -> new Candidate(r.getObject(1, UUID.class), r.getString(2), CampaignStatus.valueOf(r.getString(3)), r.getString(4), r.getInt(5), 0, 0, false)).list();
    }

    public Optional<Events.ReportLinked> linkOf(UUID campaign, UUID submissionId) {
        return jdbc.sql("select name, status from campaign where id = ?").param(campaign)
            .query((r, n) -> new Events.ReportLinked(submissionId, campaign, r.getString(1), r.getString(2), false)).optional();
    }

    public void create(UUID id, String name, String category) {
        jdbc.sql("insert into campaign(id, name, category) values (?, ?, ?)").params(id, name, category).update();
    }

    public Queue queue() {
        return jdbc.sql("select (select count(*) from campaign where status = 'CANDIDATE'), (select count(*) from dispute where status = 'OPEN'), (select count(*) from report where created_at > now() - interval '24 hours')")
            .query((r, n) -> new Queue(r.getInt(1), r.getInt(2), r.getInt(3))).single();
    }

    public Optional<CampaignStatus> lockStatus(UUID id) {
        return jdbc.sql("select status from campaign where id = ? for update").param(id).query(String.class).optional().map(CampaignStatus::valueOf);
    }

    public void setStatus(UUID id, CampaignStatus to) {
        jdbc.sql("update campaign set status = ? where id = ?").params(to.name(), id).update();
    }

    public int edit(UUID id, CampaignEditRequest r) {
        return jdbc.sql("update campaign set name = ?, description = ?, category = ? where id = ?").params(r.name().strip(), r.description(), r.category().name(), id).update();
    }

    public Optional<Events.CampaignChanged> changed(UUID id) {
        return jdbc.sql("select name, category, status from campaign where id = ?").param(id)
            .query((r, n) -> new Events.CampaignChanged(id, r.getString(1), r.getString(2), r.getString(3))).optional();
    }

    public boolean exists(UUID id) {
        return jdbc.sql("select exists(select 1 from campaign where id = ?)").param(id).query(Boolean.class).single();
    }

    public void createDemo(UUID id, String name, String description, String category, String status) {
        jdbc.sql("insert into campaign(id, name, description, category, status, demo) values (?, ?, ?, ?, ?, true)").params(id, name, description, category, status).update();
    }
}
