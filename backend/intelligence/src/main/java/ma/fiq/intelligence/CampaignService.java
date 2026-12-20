package ma.fiq.intelligence;

import io.micrometer.core.instrument.MeterRegistry;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import ma.fiq.common.cache.JsonCache;
import ma.fiq.common.events.Events;
import ma.fiq.common.events.Outbox;
import ma.fiq.common.security.Hashes;
import ma.fiq.intelligence.Dto.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Groups reports into campaigns, by the surest link there is: a shared strong indicator, then wording that is very close, then the same
 * known scam told in other words or another language. The last one only counts between reports of the same days. New campaigns need three
 * different people and always start as CANDIDATE.
 */
@Service
public class CampaignService {
    static final double SIMILAR_WITH_INDICATOR = 0.45;
    static final double SIMILAR_ALONE = 0.80;
    static final double SIMILAR_NEW = 0.72;
    static final int REPORTERS_FOR_CANDIDATE = 3;
    /** The same kind of scam months apart is a fashion, not a campaign. */
    static final int SAME_DAYS = 14;
    /** Too widely shared to link two messages. */
    static final Set<String> WEAK_DOMAINS = Set.of("bit.ly", "tinyurl.com", "t.co", "is.gd", "cutt.ly", "rb.gy", "goo.gl", "google.com", "facebook.com", "instagram.com", "whatsapp.com", "wa.me", "youtube.com", "t.me");

    private final JdbcClient jdbc;
    private final Embeddings embeddings;
    private final ReputationService reputation;
    private final KnownScams library;
    private final Outbox outbox;
    private final MeterRegistry metrics;
    private final JsonCache cache;
    private final String pepper;

    CampaignService(JdbcClient jdbc, Embeddings embeddings, ReputationService reputation, KnownScams library, Outbox outbox, MeterRegistry metrics, JsonCache cache, @Value("${fiq.pepper}") String pepper) {
        this.jdbc = jdbc;
        this.embeddings = embeddings;
        this.reputation = reputation;
        this.library = library;
        this.outbox = outbox;
        this.cache = cache;
        this.metrics = metrics;
        this.pepper = pepper;
    }

    /** Reporter identities are pseudonymous here; only the owning services know the user id. */
    String pseudonym(UUID userId) {
        return Hashes.hmac(userId.toString(), pepper);
    }

    private record Candidate(UUID id, String name, CampaignStatus status, String category, int reports, double similarity, int shared, boolean otherWords) {
        String linkedBy() {
            return otherWords ? "MEANING" : shared > 0 ? "DETAIL" : "WORDING";
        }
    }

    private Optional<Candidate> match(String vector, List<IndicatorRef> refs, String category, boolean prose, String scam) {
        return close(vector, refs, category, prose, false).or(() -> close(vector, refs, category, prose, true)).or(() -> sameScam(vector, scam));
    }

    /** A campaign of these days that tells the same scam, whatever its words; the busiest if there are several. */
    private Optional<Candidate> sameScam(String vector, String scam) {
        if (scam == null || vector == null) return Optional.empty();
        return jdbc.sql("""
            select c.id, c.name, c.status, c.category, c.report_count, coalesce((select max(1 - (r.embedding <=> cast(:v as public.vector))) from report r where r.campaign_id = c.id and r.status = 'ACCEPTED' and r.embedding_model = :m), 0)
            from campaign c where c.scam = :s and c.status <> 'REJECTED' and c.last_seen > now() - make_interval(days => :d)
            order by (select count(*) from report r where r.campaign_id = c.id and r.status = 'ACCEPTED' and r.created_at > now() - make_interval(days => :d)) desc, c.last_seen desc limit 1""")
            .param("v", vector).param("m", embeddings.model()).param("s", scam).param("d", SAME_DAYS)
            .query((r, n) -> new Candidate(r.getObject(1, UUID.class), r.getString(2), CampaignStatus.valueOf(r.getString(3)), r.getString(4), r.getInt(5), r.getDouble(6), 0, true)).optional();
    }

    /**
     * @param loose look at the reports that joined by meaning only, instead of the sure ones. Resembling one of those is again a lead by
     *     meaning: otherwise the second message like it would inherit the moderator's confirmation.
     */
    private Optional<Candidate> close(String vector, List<IndicatorRef> refs, String category, boolean prose, boolean loose) {
        Map<UUID, Double> similarity = new HashMap<>();
        Map<UUID, Integer> shared = new HashMap<>();
        if (prose) {
            jdbc.sql("""
                select n.campaign_id, max(n.sim) from (
                    select r.campaign_id, 1 - (r.embedding <=> ?::public.vector) as sim from report r
                    where r.status = 'ACCEPTED' and r.campaign_id is not null and r.embedding_model = ? and (r.linked_by is not distinct from 'MEANING') = ?
                    order by r.embedding <=> ?::public.vector limit 25) n group by n.campaign_id""").params(vector, embeddings.model(), loose, vector)
                .query((r, n) -> similarity.put(r.getObject(1, UUID.class), r.getDouble(2))).list();
        }
        List<String> strong = refs.stream().filter(CampaignService::strong).map(i -> i.type() + "|" + i.value()).toList();
        if (!strong.isEmpty()) {
            jdbc.sql("""
                select r.campaign_id, count(distinct i.id) from indicator i join report_indicator ri on ri.indicator_id = i.id join report r on r.id = ri.report_id
                where i.type || '|' || i.value in (:keys) and i.status <> 'CLEARED' and r.status = 'ACCEPTED' and r.campaign_id is not null and (r.linked_by is not distinct from 'MEANING') = :loose group by r.campaign_id""").param("keys", strong).param("loose", loose)
                .query((r, n) -> shared.put(r.getObject(1, UUID.class), r.getInt(2))).list();
        }
        var ids = new java.util.HashSet<>(similarity.keySet());
        ids.addAll(shared.keySet());
        if (ids.isEmpty()) return Optional.empty();
        return jdbc.sql("select id, name, status, category, report_count from campaign where status <> 'REJECTED' and id in (:ids)").param("ids", ids)
            .query((r, n) -> {
                UUID id = r.getObject(1, UUID.class);
                return new Candidate(id, r.getString(2), CampaignStatus.valueOf(r.getString(3)), r.getString(4), r.getInt(5), similarity.getOrDefault(id, 0.0), shared.getOrDefault(id, 0), loose);
            }).list().stream()
            .filter(c -> c.shared > 0 ? !prose || c.shared > 1 || c.similarity >= SIMILAR_WITH_INDICATOR
                : c.similarity >= SIMILAR_ALONE && (category == null || c.category.equals(category)))
            .max(Comparator.comparingDouble(c -> c.similarity + 0.5 * Math.min(c.shared, 2)));
    }

    static boolean strong(IndicatorRef i) {
        return !(i.type().equals("DOMAIN") || i.type().equals("URL")) || WEAK_DOMAINS.stream().noneMatch(d -> i.value().equals(d) || (i.type().equals("DOMAIN") && i.value().endsWith("." + d)));
    }

    public Assessment assess(AssessRequest r) {
        List<IndicatorResult> known = new ArrayList<>();
        for (IndicatorRef i : r.indicators()) reputation.find(i.type(), i.value()).ifPresent(known::add);
        boolean prose = words(r.text(), r.indicators().size()) >= 4;
        String vector = prose ? Embeddings.literal(embeddings.embed(r.text())) : null;
        KnownScam library = prose ? this.library.closest(r.text()).orElse(null) : null;
        // The caller names a scam in any wording; the library knows the ones written almost like its own.
        var match = match(vector, r.indicators(), null, prose, r.scam() != null || library == null ? r.scam() : library.family());
        return new Assessment(known, match.map(c -> new CampaignMatch(c.id, c.name, c.status, round(c.similarity), c.shared, c.reports, c.otherWords)).orElse(null), match.map(Candidate::category).orElse(null), library);
    }

    private static int words(String text, int indicators) {
        return text.strip().split("\\s+").length - indicators;
    }

    static double round(double v) {
        return Math.round(v * 100) / 100.0;
    }

    /** Takes one analysed submission into shared intelligence. Serialised so two similar reports cannot both open a campaign. */
    @Transactional
    public void ingest(Events.SubmissionAnalyzed e) {
        if (!e.contribute() || e.risk().equals("LOW") || e.risk().equals("UNKNOWN")) return;
        long start = System.nanoTime();
        jdbc.sql("select pg_advisory_xact_lock(7301)").query((r, n) -> 0).single();
        String reporter = pseudonym(e.userId());
        record Existing(UUID campaign, String name, String status) {}
        var existing = jdbc.sql("select r.campaign_id, c.name, c.status from report r left join campaign c on c.id = r.campaign_id where r.reporter = ? and r.content_hash = ?").params(reporter, e.contentHash())
            .query((r, n) -> new Existing(r.getObject(1, UUID.class), r.getString(2), r.getString(3))).optional();
        if (existing.isPresent()) {
            var x = existing.get();
            outbox.publish(Events.REPORT_LINKED, new Events.ReportLinked(e.submissionId(), x.campaign, x.name, x.status, true));
            return;
        }
        boolean prose = words(e.text(), e.indicators().size()) >= 4;
        float[] vector = embeddings.embed(e.text());
        String literal = Embeddings.literal(vector);
        var refs = e.indicators().stream().map(i -> new IndicatorRef(i.type(), i.value(), i.display())).toList();
        var match = match(literal, refs, e.category(), prose, prose ? e.scam() : null);
        insertReport(e.submissionId(), reporter, e.contentHash(), e.text(), e.language(), e.category(), e.risk(), e.score(), e.region(), literal, match.map(Candidate::id).orElse(null), match.map(Candidate::similarity).orElse(null), e.at(), false, e.scam(), match.map(Candidate::linkedBy).orElse(null));
        for (IndicatorRef i : refs) {
            UUID indicator = reputation.sight(i, reporter, e.at(), false);
            link(e.submissionId(), indicator);
            reputation.announce(indicator);
        }
        cache.evict("public:");
        UUID campaign = match.map(Candidate::id).orElseGet(() -> open(e, literal, refs, prose));
        if (campaign != null) {
            refresh(campaign);
            jdbc.sql("select name, status from campaign where id = ?").param(campaign)
                .query((r, n) -> new Events.ReportLinked(e.submissionId(), campaign, r.getString(1), r.getString(2), false)).optional().ifPresent(l -> outbox.publish(Events.REPORT_LINKED, l));
        }
        metrics.timer("fiq.campaign.processing").record(System.nanoTime() - start, java.util.concurrent.TimeUnit.NANOSECONDS);
    }

    void insertReport(UUID id, String reporter, String hash, String text, String language, String category, String risk, double score, String region, String vector, UUID campaign, Double similarity, Instant at, boolean demo, String scam, String linkedBy) {
        jdbc.sql("insert into report(id, reporter, content_hash, text, language, category, risk, score, region, embedding, embedding_model, campaign_id, similarity, created_at, demo, scam, linked_by) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?::public.vector, ?, ?, ?, ?, ?, ?, ?)")
            .params(id, reporter, hash, text, language, category, risk, score, region, vector, embeddings.model(), campaign, similarity, Timestamp.from(at), demo, scam, linkedBy).update();
    }

    void link(UUID report, UUID indicator) {
        jdbc.sql("insert into report_indicator(report_id, indicator_id) values (?, ?) on conflict do nothing").params(report, indicator).update();
    }

    /** Opens a candidate when at least three different people sent something alike that belongs to no campaign yet. */
    private UUID open(Events.SubmissionAnalyzed e, String vector, List<IndicatorRef> refs, boolean prose) {
        List<String> strong = refs.stream().filter(CampaignService::strong).map(i -> i.type() + "|" + i.value()).toList();
        record Near(UUID id, String reporter) {}
        List<Near> near = jdbc.sql("""
            select r.id, r.reporter from report r
            where r.status = 'ACCEPTED' and r.campaign_id is null and r.created_at > now() - interval '60 days' and (
                (:prose and r.embedding_model = :model and r.category = :category and 1 - (r.embedding <=> :vector::public.vector) >= :min)
                or (:prose and r.scam = :scam and r.created_at > now() - make_interval(days => :days))
                or exists (select 1 from report_indicator ri join indicator i on i.id = ri.indicator_id where ri.report_id = r.id and i.status <> 'CLEARED' and i.type || '|' || i.value in (:keys)))""")
            .param("prose", prose).param("model", embeddings.model()).param("category", e.category()).param("vector", vector).param("min", SIMILAR_NEW).param("scam", e.scam()).param("days", SAME_DAYS).param("keys", strong.isEmpty() ? List.of("-") : strong)
            .query((r, n) -> new Near(r.getObject(1, UUID.class), r.getString(2))).list();
        if (near.stream().map(Near::reporter).distinct().count() < REPORTERS_FOR_CANDIDATE) return null;
        UUID id = UUID.randomUUID();
        String name = refs.stream().filter(CampaignService::strong).map(IndicatorRef::display).findFirst().orElse("#" + id.toString().substring(0, 6).toUpperCase());
        jdbc.sql("insert into campaign(id, name, category) values (?, ?, ?)").params(id, name, e.category()).update();
        jdbc.sql("update report set campaign_id = ?, similarity = 1 - (embedding <=> ?::public.vector), linked_by = case when 1 - (embedding <=> ?::public.vector) >= " + SIMILAR_NEW + " then 'WORDING' when exists (select 1 from report_indicator ri join indicator i on i.id = ri.indicator_id where ri.report_id = report.id and i.type || '|' || i.value = any (?)) then 'DETAIL' else 'MEANING' end where id in (:ids)".replace(":ids", String.join(",", near.stream().map(x -> "'" + x.id + "'").toList()))).params(id, vector, vector, strong.toArray(String[]::new)).update();
        // The earlier reporters belong to it too: without this they would never hear that it was confirmed.
        for (Near n : near) if (!n.id.equals(e.submissionId())) outbox.publish(Events.REPORT_LINKED, new Events.ReportLinked(n.id, id, name, "CANDIDATE", false));
        history("CAMPAIGN", id, "OPENED", "system", near.size() + " similar reports");
        return id;
    }

    void history(String type, UUID id, String action, String actor, String note) {
        jdbc.sql("insert into history(target_type, target_id, action, actor, note) values (?, ?, ?, ?, ?)").params(type, id, action, actor, note).update();
    }

    /** Recomputes aggregates from reports, so they can never drift. Confidence grows with independent people and agreement. */
    void refresh(UUID id) {
        jdbc.sql("""
            update campaign c set report_count = x.reports, reporter_count = x.people, first_seen = x.first, last_seen = x.last,
                confidence = round(((1 - exp(-x.people / 6.0)) * (0.5 + 0.5 * coalesce(x.agreement, 0.8)))::numeric, 2),
                scam = case when 2 * x.telling >= x.reports then x.scam end
            from (select count(*) as reports, count(distinct reporter) as people, min(created_at) as first, max(created_at) as last, avg(similarity) as agreement, mode() within group (order by scam) as scam,
                         (select count(*) from report s where s.campaign_id = ? and s.status = 'ACCEPTED' and s.scam is not null group by s.scam order by 1 desc limit 1) as telling
                  from report where campaign_id = ? and status = 'ACCEPTED') x
            where c.id = ? and x.reports > 0""").params(id, id, id).update();
    }
}
