package ma.fiq.intelligence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import ma.fiq.common.Limits;
import ma.fiq.common.Region;
import ma.fiq.common.cache.JsonCache;
import ma.fiq.common.error.ApiException;
import ma.fiq.common.text.Categories;
import ma.fiq.common.web.PageResult;
import ma.fiq.intelligence.Dto.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** Read side of the radar. Everything here is an aggregate over accepted reports. */
@Service
public class RadarService {
    private static final String CAMPAIGN = """
        select c.*, (select count(*) from report r where r.campaign_id = c.id and r.status = 'ACCEPTED' and r.created_at > now() - interval '7 days') as recent,
               (select count(*) from report r where r.campaign_id = c.id and r.status = 'ACCEPTED' and r.created_at between now() - interval '14 days' and now() - interval '7 days') as previous
        from campaign c\s""";
    private final JdbcClient jdbc;
    private final JsonCache cache;
    private final ReputationService reputation;

    RadarService(JdbcClient jdbc, JsonCache cache, ReputationService reputation) {
        this.jdbc = jdbc;
        this.cache = cache;
        this.reputation = reputation;
    }

    static CampaignSummary summary(ResultSet r, int n) throws SQLException {
        Instant last = r.getTimestamp("last_seen").toInstant();
        long days = Duration.between(last, Instant.now()).toDays();
        int recent = r.getInt("recent");
        int previous = r.getInt("previous");
        return new CampaignSummary(r.getObject("id", UUID.class), r.getString("name"), Categories.valueOf(r.getString("category")), CampaignStatus.valueOf(r.getString("status")),
            days <= 10 ? Activity.ACTIVE : days <= 30 ? Activity.COOLING : Activity.DORMANT, r.getDouble("confidence"), r.getInt("report_count"), r.getInt("reporter_count"), recent,
            previous == 0 ? null : (int) Math.round((recent - previous) * 100.0 / previous), r.getTimestamp("first_seen").toInstant(), last, r.getBoolean("demo"), r.getString("scam"));
    }

    public Radar radar(int days, Categories category, Source source) {
        return cache.get("public:radar:" + days + ":" + category + ":" + source, Duration.ofSeconds(20), Radar.class, () -> load(days, category, source));
    }

    private Radar load(int days, Categories category, Source source) {
        Bucket bucket = days <= 90 ? Bucket.DAY : days <= 400 ? Bucket.WEEK : Bucket.MONTH;
        String b = bucket.name().toLowerCase();
        // Whole buckets only, so the total, the map and the chart always add up to the same number.
        String start = "date_trunc('" + b + "', now() - make_interval(days => :d - 1))";
        String where = " from report where status = 'ACCEPTED' and created_at >= " + start + " and (cast(:c as text) is null or category = :c) and (:all or not demo) ";
        String c = category == null ? null : category.name();
        boolean all = source == Source.ALL;
        record Totals(int reports, int demo) {}
        Totals t = jdbc.sql("select count(*), count(*) filter (where demo)" + where).param("d", days).param("c", c).param("all", all).query((r, n) -> new Totals(r.getInt(1), r.getInt(2))).single();
        var regions = jdbc.sql("select region, count(*), count(distinct reporter collate \"C\"), mode() within group (order by category collate \"C\")" + where + "and region is not null group by region").param("d", days).param("c", c).param("all", all).query(RadarService::region).list();
        var categories = jdbc.sql("select category, count(*)" + where + "group by category order by 2 desc").param("d", days).param("c", c).param("all", all)
            .query((r, n) -> new CategoryCount(Categories.valueOf(r.getString(1)), r.getInt(2))).list();
        var timeline = jdbc.sql("""
            select g.day::date, coalesce(r.n, 0) from generate_series(\s""" + start + """
            , date_trunc(:b, now()), cast('1 ' || :b as interval)) g(day)
            left join (select date_trunc(:b, created_at) as day, count(*) as n\s""" + where + "group by 1) r on r.day = g.day order by 1").param("b", b).param("d", days).param("c", c).param("all", all).query((r, n) -> new DayCount(r.getObject(1, LocalDate.class), r.getInt(2))).list();
        var trending = jdbc.sql(CAMPAIGN + "where c.status <> 'REJECTED' and c.reporter_count >= 3 and (cast(:c as text) is null or c.category = :c) and (:all or not c.demo) order by recent desc, c.last_seen desc limit 6").param("c", c).param("all", all).query(RadarService::summary).list();
        int active = jdbc.sql("select count(*) from campaign where status <> 'REJECTED' and reporter_count >= 3 and last_seen > now() - interval '10 days' and (cast(:c as text) is null or category = :c) and (:all or not demo)").param("c", c).param("all", all).query(Integer.class).single();
        return new Radar(days, bucket, t.reports, t.demo, t.reports - t.demo, active, regions, categories, timeline, trending, Instant.now());
    }

    private static RegionCount region(ResultSet r, int n) throws SQLException {
        boolean few = r.getInt(3) < Limits.K_ANONYMITY;
        return new RegionCount(Region.valueOf(r.getString(1)), few ? null : r.getInt(2), few ? null : r.getInt(3), few ? null : Categories.valueOf(r.getString(4)), few);
    }

    public PageResult<CampaignSummary> campaigns(String q, Categories category, CampaignStatus status, int page, int size, boolean moderator) {
        String where = " where (cast(:c as text) is null or c.category = :c) and (cast(:s as text) is null or c.status = :s) and (:m or (c.status <> 'REJECTED' and c.reporter_count >= 3))"
            + " and (:q = '' or c.name ilike '%' || :q || '%' or c.description ilike '%' || :q || '%')";
        String like = q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        String c = category == null ? null : category.name();
        String s = status == null ? null : status.name();
        long total = jdbc.sql("select count(*) from campaign c" + where).param("c", c).param("s", s).param("m", moderator).param("q", like).query(Long.class).single();
        var items = jdbc.sql(CAMPAIGN + where + " order by c.last_seen desc limit :l offset :o").param("c", c).param("s", s).param("m", moderator).param("q", like).param("l", size).param("o", (long) page * size).query(RadarService::summary).list();
        return new PageResult<>(items, total, page, size);
    }

    public CampaignDetail campaign(UUID id, boolean moderator) {
        record Head(CampaignSummary summary, String description) {}
        Head h = jdbc.sql(CAMPAIGN + "where c.id = ?").param(id).query((r, n) -> new Head(summary(r, n), r.getString("description"))).optional()
            .filter(x -> moderator || (x.summary.status() != CampaignStatus.REJECTED && x.summary.reporters() >= Limits.K_ANONYMITY)).orElseThrow(ApiException::notFound);
        record Sample(String text, String language) {}
        Sample sample = jdbc.sql("select text, language from report where campaign_id = ? and status = 'ACCEPTED' order by similarity desc nulls last, created_at limit 1").param(id).query((r, n) -> new Sample(r.getString(1), r.getString(2))).optional().orElse(new Sample(null, null));
        // One example per language, the most common first, so people recognise the scam in the words they received.
        var tellings = jdbc.sql("""
            select language, (array_agg(text order by n desc, text collate "C"))[1], sum(n) from (
                select language, text, count(*) as n from report where campaign_id = ? and status = 'ACCEPTED' and language is not null and language not in ('UNKNOWN', 'MIXED') group by language, text) t
            group by language order by 3 desc limit 5""").param(id).query((r, n) -> new Telling(r.getString(1), r.getString(2), r.getInt(3))).list();
        var regions = jdbc.sql("select region, count(*), count(distinct reporter collate \"C\"), mode() within group (order by category collate \"C\") from report where campaign_id = ? and status = 'ACCEPTED' and region is not null group by region").param(id).query(RadarService::region).list();
        var timeline = jdbc.sql("select g.day::date, count(r.id) from generate_series(greatest(cast(? as timestamptz), ?::timestamptz - interval '89 days')::date, ?::timestamptz::date, interval '1 day') g(day) left join report r on r.campaign_id = ? and r.status = 'ACCEPTED' and r.created_at >= g.day and r.created_at < g.day + interval '1 day' group by 1 order by 1")
            .params(java.sql.Timestamp.from(h.summary.firstSeen()), java.sql.Timestamp.from(h.summary.lastSeen()), java.sql.Timestamp.from(h.summary.lastSeen()), id)
            .query((r, n) -> new DayCount(r.getObject(1, LocalDate.class), r.getInt(2))).list();
        return new CampaignDetail(h.summary, h.description, sample.text, sample.language, tellings, regions, timeline, reputation.ofCampaign(id), history("CAMPAIGN", id, moderator));
    }

    List<HistoryItem> history(String type, UUID id, boolean moderator) {
        String sql = "select target_type, target_id, action, actor, note, at from history" + (type == null ? "" : " where target_type = :t and target_id = :i") + " order by at desc, id desc limit 60";
        var q = jdbc.sql(sql);
        if (type != null) q = q.param("t", type).param("i", id);
        return new ArrayList<>(q.query((r, n) -> new HistoryItem(r.getString(1), r.getObject(2, UUID.class), r.getString(3), moderator ? r.getString(4) : null, moderator ? r.getString(5) : null, r.getTimestamp(6).toInstant())).list());
    }
}
