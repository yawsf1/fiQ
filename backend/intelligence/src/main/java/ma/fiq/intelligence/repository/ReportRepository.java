package ma.fiq.intelligence.repository;



import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import ma.fiq.common.Region;
import ma.fiq.common.text.Categories;
import ma.fiq.intelligence.model.Dto.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class ReportRepository {
    private final JdbcClient jdbc;

    public ReportRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    private static final String FOUND = " from report r left join campaign c on c.id = r.campaign_id where (cast(:c as uuid) is null or r.campaign_id = :c) and (not :u or r.campaign_id is null)";

    public record Linked(UUID campaign, String name, String status) {}

    public record Near(UUID id, String reporter) {}

    public record Rejected(UUID campaign, String reporter) {}

    /** How close each campaign comes to a message, by its nearest reports. */
    public Map<UUID, Double> similarity(String vector, String model, boolean loose) {
        Map<UUID, Double> similarity = new HashMap<>();
        jdbc.sql("""
            select n.campaign_id, max(n.sim) from (
                select r.campaign_id, 1 - (r.embedding <=> ?::public.vector) as sim from report r
                where r.status = 'ACCEPTED' and r.campaign_id is not null and r.embedding_model = ? and (r.linked_by is not distinct from 'MEANING') = ?
                order by r.embedding <=> ?::public.vector limit 25) n group by n.campaign_id""").params(vector, model, loose, vector)
            .query((r, n) -> similarity.put(r.getObject(1, UUID.class), r.getDouble(2))).list();
        return similarity;
    }

    /** How many numbers, links or accounts each campaign has in common with a message. */
    public Map<UUID, Integer> sharedIndicators(List<String> strong, boolean loose) {
        Map<UUID, Integer> shared = new HashMap<>();
        jdbc.sql("""
            select r.campaign_id, count(distinct i.id) from indicator i join report_indicator ri on ri.indicator_id = i.id join report r on r.id = ri.report_id
            where i.type || '|' || i.value in (:keys) and i.status <> 'CLEARED' and r.status = 'ACCEPTED' and r.campaign_id is not null and (r.linked_by is not distinct from 'MEANING') = :loose group by r.campaign_id""").param("keys", strong).param("loose", loose)
            .query((r, n) -> shared.put(r.getObject(1, UUID.class), r.getInt(2))).list();
        return shared;
    }

    public void insert(UUID id, String reporter, String hash, String text, String language, String category, String risk, double score, String region, String vector, String model, UUID campaign, Double similarity, Instant at, boolean demo, String scam, String linkedBy) {
        jdbc.sql("insert into report(id, reporter, content_hash, text, language, category, risk, score, region, embedding, embedding_model, campaign_id, similarity, created_at, demo, scam, linked_by) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?::public.vector, ?, ?, ?, ?, ?, ?, ?)")
            .params(id, reporter, hash, text, language, category, risk, score, region, vector, model, campaign, similarity, Timestamp.from(at), demo, scam, linkedBy).update();
    }

    public void link(UUID report, UUID indicator) {
        jdbc.sql("insert into report_indicator(report_id, indicator_id) values (?, ?) on conflict do nothing").params(report, indicator).update();
    }

    public void lock() {
        jdbc.sql("select pg_advisory_xact_lock(7301)").query((r, n) -> 0).single();
    }

    public Optional<Linked> sameAs(String reporter, String contentHash) {
        return jdbc.sql("select r.campaign_id, c.name, c.status from report r left join campaign c on c.id = r.campaign_id where r.reporter = ? and r.content_hash = ?").params(reporter, contentHash)
            .query((r, n) -> new Linked(r.getObject(1, UUID.class), r.getString(2), r.getString(3))).optional();
    }

    public List<Near> unlinkedLike(boolean prose, String model, String category, String vector, double min, String scam, int days, List<String> strong) {
        return jdbc.sql("""
            select r.id, r.reporter from report r
            where r.status = 'ACCEPTED' and r.campaign_id is null and r.created_at > now() - interval '60 days' and (
                (:prose and r.embedding_model = :model and r.category = :category and 1 - (r.embedding <=> :vector::public.vector) >= :min)
                or (:prose and r.scam = :scam and r.created_at > now() - make_interval(days => :days))
                or exists (select 1 from report_indicator ri join indicator i on i.id = ri.indicator_id where ri.report_id = r.id and i.status <> 'CLEARED' and i.type || '|' || i.value in (:keys)))""")
            .param("prose", prose).param("model", model).param("category", category).param("vector", vector).param("min", min).param("scam", scam).param("days", days).param("keys", strong.isEmpty() ? List.of("-") : strong)
            .query((r, n) -> new Near(r.getObject(1, UUID.class), r.getString(2))).list();
    }

    public void join(UUID campaignId, String vector, double min, List<String> strong, List<UUID> ids) {
        jdbc.sql("update report set campaign_id = ?, similarity = 1 - (embedding <=> ?::public.vector), linked_by = case when 1 - (embedding <=> ?::public.vector) >= " + min + " then 'WORDING' when exists (select 1 from report_indicator ri join indicator i on i.id = ri.indicator_id where ri.report_id = report.id and i.type || '|' || i.value = any (?)) then 'DETAIL' else 'MEANING' end where id in (:ids)".replace(":ids", String.join(",", ids.stream().map(x -> "'" + x + "'").toList()))).params(campaignId, vector, vector, strong.toArray(String[]::new)).update();
    }

    public void confirmLinks(UUID campaignId) {
        jdbc.sql("update report set linked_by = 'MODERATOR' where campaign_id = ? and linked_by = 'MEANING' and status = 'ACCEPTED'").param(campaignId).update();
    }

    public long count(UUID campaignId, boolean unlinked) {
        return jdbc.sql("select count(*)" + FOUND).param("c", campaignId).param("u", unlinked).query(Long.class).single();
    }

    public List<ReportItem> page(UUID campaignId, boolean unlinked, int page) {
        return jdbc.sql("select r.*, c.name as campaign_name" + FOUND + " order by r.created_at desc limit 20 offset :o").param("c", campaignId).param("u", unlinked).param("o", page * 20L)
            .query((r, n) -> {
                String region = r.getString("region");
                return new ReportItem(r.getObject("id", UUID.class), r.getString("text"), r.getString("language"), Categories.valueOf(r.getString("category")), r.getString("risk"), r.getDouble("score"), region == null ? null : Region.valueOf(region),
                    r.getObject("campaign_id", UUID.class), r.getString("campaign_name"), (Double) r.getObject("similarity"), r.getString("status"), r.getBoolean("demo"), r.getTimestamp("created_at").toInstant(), r.getString("scam"), r.getString("linked_by"));
            }).list();
    }

    public Optional<Rejected> reject(UUID id) {
        return jdbc.sql("update report set status = 'REJECTED' where id = ? and status = 'ACCEPTED' returning campaign_id, reporter").param(id).query((x, n) -> new Rejected(x.getObject(1, UUID.class), x.getString(2))).optional();
    }

    public boolean hasDemo() {
        return jdbc.sql("select exists(select 1 from report where demo)").query(Boolean.class).single();
    }

    public int nameDemo(UUID campaignId, String scam) {
        return jdbc.sql("update report set scam = ?, linked_by = 'DETAIL' where campaign_id = ? and demo and scam is null").params(scam, campaignId).update();
    }
}
