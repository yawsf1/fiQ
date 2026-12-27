package ma.fiq.intelligence.repository;



import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import ma.fiq.common.Limits;
import ma.fiq.common.Region;
import ma.fiq.common.text.Categories;
import ma.fiq.intelligence.model.Dto.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Totals over accepted reports. Small regions leave here already hidden. */
@Repository
public class RadarRepository {
    private final JdbcClient jdbc;

    public RadarRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    private static final String CAMPAIGN = """
        select c.*, (select count(*) from report r where r.campaign_id = c.id and r.status = 'ACCEPTED' and r.created_at > now() - interval '7 days') as recent,
               (select count(*) from report r where r.campaign_id = c.id and r.status = 'ACCEPTED' and r.created_at between now() - interval '14 days' and now() - interval '7 days') as previous
        from campaign c\s""";

    private static CampaignSummary summary(ResultSet r, int n) throws SQLException {
        Instant last = r.getTimestamp("last_seen").toInstant();
        long days = Duration.between(last, Instant.now()).toDays();
        int recent = r.getInt("recent");
        int previous = r.getInt("previous");
        return new CampaignSummary(r.getObject("id", UUID.class), r.getString("name"), Categories.valueOf(r.getString("category")), CampaignStatus.valueOf(r.getString("status")),
            days <= 10 ? Activity.ACTIVE : days <= 30 ? Activity.COOLING : Activity.DORMANT, r.getDouble("confidence"), r.getInt("report_count"), r.getInt("reporter_count"), recent,
            previous == 0 ? null : (int) Math.round((recent - previous) * 100.0 / previous), r.getTimestamp("first_seen").toInstant(), last, r.getBoolean("demo"), r.getString("scam"));
    }

    private static RegionCount region(ResultSet r, int n) throws SQLException {
        boolean few = r.getInt(3) < Limits.K_ANONYMITY;
        return new RegionCount(Region.valueOf(r.getString(1)), few ? null : r.getInt(2), few ? null : r.getInt(3), few ? null : Categories.valueOf(r.getString(4)), few);
    }

    private static final String SEARCH = " where (cast(:c as text) is null or c.category = :c) and (cast(:s as text) is null or c.status = :s) and (:m or (c.status <> 'REJECTED' and c.reporter_count >= 3))"
            + " and (:q = '' or c.name ilike '%' || :q || '%' or c.description ilike '%' || :q || '%')";

    private static String unit(Bucket bucket) {
        return bucket.name().toLowerCase();
    }

    /** Whole buckets only, so the total, the map and the chart always add up to the same number. */
    private static String start(Bucket bucket) {
        return "date_trunc('" + unit(bucket) + "', now() - make_interval(days => :d - 1))";
    }

    private static String where(Bucket bucket) {
        return " from report where status = 'ACCEPTED' and created_at >= " + start(bucket) + " and (cast(:c as text) is null or category = :c) and (:all or not demo) ";
    }

    public record Totals(int reports, int demo) {}

    public record Head(CampaignSummary summary, String description) {}

    public record Sample(String text, String language) {}

    public Totals totals(Bucket bucket, int days, String category, boolean all) {
        return jdbc.sql("select count(*), count(*) filter (where demo)" + where(bucket)).param("d", days).param("c", category).param("all", all).query((r, n) -> new Totals(r.getInt(1), r.getInt(2))).single();
    }

    public List<RegionCount> regions(Bucket bucket, int days, String category, boolean all) {
        return jdbc.sql("select region, count(*), count(distinct reporter collate \"C\"), mode() within group (order by category collate \"C\")" + where(bucket) + "and region is not null group by region").param("d", days).param("c", category).param("all", all).query(RadarRepository::region).list();
    }

    public List<CategoryCount> categories(Bucket bucket, int days, String category, boolean all) {
        return jdbc.sql("select category, count(*)" + where(bucket) + "group by category order by 2 desc").param("d", days).param("c", category).param("all", all)
            .query((r, n) -> new CategoryCount(Categories.valueOf(r.getString(1)), r.getInt(2))).list();
    }

    public List<DayCount> timeline(Bucket bucket, int days, String category, boolean all) {
        return jdbc.sql("""
            select g.day::date, coalesce(r.n, 0) from generate_series(\s""" + start(bucket) + """
            , date_trunc(:b, now()), cast('1 ' || :b as interval)) g(day)
            left join (select date_trunc(:b, created_at) as day, count(*) as n\s""" + where(bucket) + "group by 1) r on r.day = g.day order by 1").param("b", unit(bucket)).param("d", days).param("c", category).param("all", all).query((r, n) -> new DayCount(r.getObject(1, LocalDate.class), r.getInt(2))).list();
    }

    public List<CampaignSummary> trending(String category, boolean all) {
        return jdbc.sql(CAMPAIGN + "where c.status <> 'REJECTED' and c.reporter_count >= 3 and (cast(:c as text) is null or c.category = :c) and (:all or not c.demo) order by recent desc, c.last_seen desc limit 6").param("c", category).param("all", all).query(RadarRepository::summary).list();
    }

    public int active(String category, boolean all) {
        return jdbc.sql("select count(*) from campaign where status <> 'REJECTED' and reporter_count >= 3 and last_seen > now() - interval '10 days' and (cast(:c as text) is null or category = :c) and (:all or not demo)").param("c", category).param("all", all).query(Integer.class).single();
    }

    public long count(String category, String status, boolean moderator, String like) {
        return jdbc.sql("select count(*) from campaign c" + SEARCH).param("c", category).param("s", status).param("m", moderator).param("q", like).query(Long.class).single();
    }

    public List<CampaignSummary> search(String category, String status, boolean moderator, String like, int page, int size) {
        return jdbc.sql(CAMPAIGN + SEARCH + " order by c.last_seen desc limit :l offset :o").param("c", category).param("s", status).param("m", moderator).param("q", like).param("l", size).param("o", (long) page * size).query(RadarRepository::summary).list();
    }

    public Optional<Head> head(UUID id) {
        return jdbc.sql(CAMPAIGN + "where c.id = ?").param(id).query((r, n) -> new Head(summary(r, n), r.getString("description"))).optional();
    }

    public Optional<Sample> sample(UUID id) {
        return jdbc.sql("select text, language from report where campaign_id = ? and status = 'ACCEPTED' order by similarity desc nulls last, created_at limit 1").param(id).query((r, n) -> new Sample(r.getString(1), r.getString(2))).optional();
    }

    public List<Telling> tellings(UUID id) {
        return jdbc.sql("""
            select language, (array_agg(text order by n desc, text collate "C"))[1], sum(n) from (
                select language, text, count(*) as n from report where campaign_id = ? and status = 'ACCEPTED' and language is not null and language not in ('UNKNOWN', 'MIXED') group by language, text) t
            group by language order by 3 desc limit 5""").param(id).query((r, n) -> new Telling(r.getString(1), r.getString(2), r.getInt(3))).list();
    }

    public List<RegionCount> regionsOf(UUID id) {
        return jdbc.sql("select region, count(*), count(distinct reporter collate \"C\"), mode() within group (order by category collate \"C\") from report where campaign_id = ? and status = 'ACCEPTED' and region is not null group by region").param(id).query(RadarRepository::region).list();
    }

    public List<DayCount> timelineOf(UUID id, Instant first, Instant last) {
        return jdbc.sql("select g.day::date, count(r.id) from generate_series(greatest(cast(? as timestamptz), ?::timestamptz - interval '89 days')::date, ?::timestamptz::date, interval '1 day') g(day) left join report r on r.campaign_id = ? and r.status = 'ACCEPTED' and r.created_at >= g.day and r.created_at < g.day + interval '1 day' group by 1 order by 1")
            .params(java.sql.Timestamp.from(first), java.sql.Timestamp.from(last), java.sql.Timestamp.from(last), id)
            .query((r, n) -> new DayCount(r.getObject(1, LocalDate.class), r.getInt(2))).list();
    }
}
