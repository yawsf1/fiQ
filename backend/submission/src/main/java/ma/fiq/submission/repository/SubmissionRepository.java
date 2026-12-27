package ma.fiq.submission.repository;



import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import ma.fiq.common.events.Events;
import ma.fiq.submission.model.Dto.*;
import ma.fiq.submission.model.Dto.Analysis;
import ma.fiq.submission.model.Dto.CampaignMatch;
import ma.fiq.submission.model.Dto.Kind;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

@Repository
public class SubmissionRepository {
    private final JdbcClient jdbc;
    private final JsonMapper json;

    public SubmissionRepository(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    private static final String FILTER = " from submission where user_id = :u and (cast(:r as text) is null or risk = :r)";

    public record Work(UUID userId, Kind kind, String content, String locale, Instant createdAt) {}

    private SubmissionView view(ResultSet r, int n) throws SQLException {
        String result = r.getString("result");
        Timestamp done = r.getTimestamp("completed_at");
        Analysis a = result == null ? null : json.readValue(result, Analysis.class);
        UUID campaign = r.getObject("campaign_id", UUID.class);
        if (a != null && campaign != null && a.campaign() == null) {
            // Linked after analysis, once enough other people reported the same thing.
            a = new Analysis(a.risk(), a.score(), a.category(), a.language(), a.signals(), a.indicators(), new CampaignMatch(campaign, r.getString("campaign_name"), r.getString("campaign_status"), 0, 0, 0, false),
                a.modelConfidence(), a.indicatorReputation(), a.campaignVerified(), a.mode(), a.explanation(), a.actions(), a.model(), a.promptVersion(), a.scam());
        }
        return new SubmissionView(r.getObject("id", UUID.class), Kind.valueOf(r.getString("kind")), r.getString("content"), Status.valueOf(r.getString("status")), r.getBoolean("duplicate"), a,
            r.getTimestamp("created_at").toInstant(), done == null ? null : done.toInstant(), r.getBoolean("demo"));
    }

    public Optional<SubmissionView> byKey(UUID userId, String key) {
        return jdbc.sql("select * from submission where user_id = ? and idempotency_key = ?").params(userId, key).query(this::view).optional();
    }

    public void lockPerson(UUID userId) {
        jdbc.sql("select pg_advisory_xact_lock(hashtextextended(?, 0))").param(userId.toString()).query((r, i) -> 0).single();
    }

    public int create(UUID id, UUID userId, String key, Kind kind, String content, String contentHash, String locale) {
        return jdbc.sql("insert into submission(id, user_id, idempotency_key, kind, content, content_hash, locale, status) values (?, ?, ?, ?, ?, ?, ?, 'RECEIVED') on conflict (user_id, idempotency_key) do nothing")
            .params(id, userId, key, kind.name(), content, contentHash, locale).update();
    }

    public int complete(UUID id, UUID userId, String text, String contentHash) {
        return jdbc.sql("update submission set content = ?, content_hash = ?, status = 'RECEIVED' where id = ? and user_id = ? and status = 'NEEDS_INPUT'").params(text, contentHash, id, userId).update();
    }

    public Optional<Work> start(UUID id) {
        return jdbc.sql("update submission set status = 'ANALYZING' where id = ? and status in ('RECEIVED', 'ANALYZING') returning user_id, kind, content, locale, created_at").param(id)
            .query((r, n) -> new Work(r.getObject(1, UUID.class), Kind.valueOf(r.getString(2)), r.getString(3), r.getString(4), r.getTimestamp(5).toInstant())).optional();
    }

    public void needsInput(UUID id) {
        jdbc.sql("update submission set status = 'NEEDS_INPUT' where id = ?").param(id).update();
    }

    public void setContent(UUID id, String text, String contentHash) {
        jdbc.sql("update submission set content = ?, content_hash = ? where id = ?").params(text, contentHash, id).update();
    }

    public boolean sentBefore(UUID id, UUID userId, String contentHash, Instant createdAt) {
        return jdbc.sql("select exists(select 1 from submission where user_id = ? and content_hash = ? and id <> ? and created_at < ? and status = 'COMPLETED')")
            .params(userId, contentHash, id, Timestamp.from(createdAt)).query(Boolean.class).single();
    }

    public int finish(UUID id, Analysis a, boolean duplicate) {
        return jdbc.sql("update submission set status = 'COMPLETED', risk = ?, score = ?, category = ?, language = ?, result = ?::jsonb, duplicate = ?, campaign_id = ?, campaign_name = ?, campaign_status = ?, completed_at = now() where id = ? and status = 'ANALYZING'")
            .params(a.risk().name(), a.score(), a.category(), a.language(), json.writeValueAsString(a), duplicate, a.campaign() == null ? null : a.campaign().id(),
                a.campaign() == null ? null : a.campaign().name(), a.campaign() == null ? null : a.campaign().status(), id).update();
    }

    public int failStuck() {
        return jdbc.sql("update submission set status = 'FAILED' where status in ('RECEIVED', 'ANALYZING') and created_at < now() - interval '5 minutes'").update();
    }

    public Optional<SubmissionView> find(UUID id, UUID userId) {
        return jdbc.sql("select * from submission where id = ? and user_id = ?").params(id, userId).query(this::view).optional();
    }

    public long count(UUID userId, String risk) {
        return jdbc.sql("select count(*)" + FILTER).param("u", userId).param("r", risk).query(Long.class).single();
    }

    public List<SubmissionSummary> page(UUID userId, String risk, int page, int size) {
        return jdbc.sql("select *" + FILTER + " order by created_at desc limit :l offset :o").param("u", userId).param("r", risk).param("l", size).param("o", (long) page * size)
            .query((r, n) -> {
                String content = r.getString("content");
                String k = r.getString("risk");
                return new SubmissionSummary(r.getObject("id", UUID.class), Kind.valueOf(r.getString("kind")), content == null ? null : content.substring(0, Math.min(140, content.length())),
                    Status.valueOf(r.getString("status")), k == null ? null : Risk.valueOf(k), r.getString("category"), r.getObject("campaign_id", UUID.class), r.getString("campaign_name"), r.getBoolean("duplicate"), r.getTimestamp("created_at").toInstant());
            }).list();
    }

    public int delete(UUID id, UUID userId) {
        return jdbc.sql("delete from submission where id = ? and user_id = ?").params(id, userId).update();
    }

    public Optional<SubmissionView> any(UUID id) {
        return jdbc.sql("select * from submission where id = ?").param(id).query(this::view).optional();
    }

    public Optional<Shared> shared(UUID id) {
        return jdbc.sql("select user_id, risk, category, content from submission where id = ?").param(id).query((r, n) -> new Shared(r.getObject(1, UUID.class), r.getString(2), r.getString(3), r.getString(4))).optional();
    }

    public void link(Events.ReportLinked e) {
        jdbc.sql("update submission set campaign_id = ?, campaign_name = ?, campaign_status = ? where id = ?").params(e.campaignId(), e.campaignName(), e.campaignStatus(), e.submissionId()).update();
    }

    public void unlink(UUID campaignId) {
        jdbc.sql("update submission set campaign_id = null, campaign_name = null, campaign_status = null where campaign_id = ?").param(campaignId).update();
    }

    public void campaignChanged(Events.CampaignChanged e) {
        jdbc.sql("update submission set campaign_name = ?, campaign_status = ? where campaign_id = ?").params(e.name(), e.status(), e.campaignId()).update();
    }

    public List<UUID> ownersIn(UUID campaignId) {
        return jdbc.sql("select distinct user_id from submission where campaign_id = ?").param(campaignId).query(UUID.class).list();
    }

    public boolean hasDemo() {
        return jdbc.sql("select exists(select 1 from submission where demo)").query(Boolean.class).single();
    }

    public void createDemo(UUID id, UUID userId, String key, Kind kind, String text, String language, Analysis a, CampaignMatch match, Instant at) {
        jdbc.sql("""
            insert into submission(id, user_id, idempotency_key, kind, content, locale, status, risk, score, category, language, result, campaign_id, campaign_name, campaign_status, demo, created_at, completed_at)
            values (?, ?, ?, ?, ?, ?, 'COMPLETED', ?, ?, ?, ?, ?::jsonb, ?, ?, ?, true, ?, ?) on conflict do nothing""")
            .params(id, userId, key, kind.name(), text, language, a.risk().name(), a.score(), a.category(), a.language(), json.writeValueAsString(a),
                match == null ? null : match.id(), match == null ? null : match.name(), match == null ? null : match.status(), Timestamp.from(at), Timestamp.from(at.plusSeconds(2)))
            .update();
    }
}
