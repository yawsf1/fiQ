package ma.fiq.intelligence.service;

import io.micrometer.core.instrument.MeterRegistry;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import ma.fiq.common.cache.JsonCache;
import ma.fiq.common.events.Events;
import ma.fiq.common.events.Outbox;
import ma.fiq.common.security.Hashes;
import ma.fiq.intelligence.model.Candidate;
import ma.fiq.intelligence.model.Dto.*;
import ma.fiq.intelligence.repository.CampaignRepository;
import ma.fiq.intelligence.repository.HistoryRepository;
import ma.fiq.intelligence.repository.ReportRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Groups reports into campaigns, by the surest link there is: a shared strong indicator, then wording that is very close, then the same
 * known scam told in other words or another language. The last one only counts between reports of the same days. New campaigns need three
 * different people and always start as CANDIDATE.
 */
@Service
public class CampaignService {
    public static final double SIMILAR_WITH_INDICATOR = 0.45;
    public static final double SIMILAR_ALONE = 0.80;
    public static final double SIMILAR_NEW = 0.72;
    public static final int REPORTERS_FOR_CANDIDATE = 3;
    /** The same kind of scam months apart is a fashion, not a campaign. */
    public static final int SAME_DAYS = 14;
    /** Too widely shared to link two messages. */
    public static final Set<String> WEAK_DOMAINS = Set.of("bit.ly", "tinyurl.com", "t.co", "is.gd", "cutt.ly", "rb.gy", "goo.gl", "google.com", "facebook.com", "instagram.com", "whatsapp.com", "wa.me", "youtube.com", "t.me");

    private final CampaignRepository campaigns;
    private final ReportRepository reports;
    private final Embeddings embeddings;
    private final ReputationService reputation;
    private final KnownScams library;
    private final HistoryRepository history;
    private final Outbox outbox;
    private final MeterRegistry metrics;
    private final JsonCache cache;
    private final String pepper;

    public CampaignService(CampaignRepository campaigns, ReportRepository reports, Embeddings embeddings, ReputationService reputation, KnownScams library, HistoryRepository history, Outbox outbox, MeterRegistry metrics, JsonCache cache, @Value("${fiq.pepper}") String pepper) {
        this.campaigns = campaigns;
        this.reports = reports;
        this.embeddings = embeddings;
        this.reputation = reputation;
        this.library = library;
        this.history = history;
        this.outbox = outbox;
        this.cache = cache;
        this.metrics = metrics;
        this.pepper = pepper;
    }

    /** Reporter identities are pseudonymous here; only the owning services know the user id. */
    public String pseudonym(UUID userId) {
        return Hashes.hmac(userId.toString(), pepper);
    }

    private Optional<Candidate> match(String vector, List<IndicatorRef> refs, String category, boolean prose, String scam) {
        return close(vector, refs, category, prose, false).or(() -> close(vector, refs, category, prose, true)).or(() -> sameScam(vector, scam));
    }

    /** A campaign of these days that tells the same scam, whatever its words; the busiest if there are several. */
    private Optional<Candidate> sameScam(String vector, String scam) {
        if (scam == null || vector == null) return Optional.empty();
        return campaigns.sameScam(vector, embeddings.model(), scam, SAME_DAYS);
    }

    /**
     * @param loose look at the reports that joined by meaning only, instead of the sure ones. Resembling one of those is again a lead by
     *     meaning: otherwise the second message like it would inherit the moderator's confirmation.
     */
    private Optional<Candidate> close(String vector, List<IndicatorRef> refs, String category, boolean prose, boolean loose) {
        Map<UUID, Double> similarity = prose ? reports.similarity(vector, embeddings.model(), loose) : Map.of();
        List<String> strong = refs.stream().filter(CampaignService::strong).map(i -> i.type() + "|" + i.value()).toList();
        Map<UUID, Integer> shared = strong.isEmpty() ? Map.of() : reports.sharedIndicators(strong, loose);
        var ids = new java.util.HashSet<>(similarity.keySet());
        ids.addAll(shared.keySet());
        if (ids.isEmpty()) return Optional.empty();
        return campaigns.among(ids).stream()
            .map(c -> c.resembling(similarity.getOrDefault(c.id(), 0.0), shared.getOrDefault(c.id(), 0), loose))
            .filter(c -> c.shared() > 0 ? !prose || c.shared() > 1 || c.similarity() >= SIMILAR_WITH_INDICATOR
                : c.similarity() >= SIMILAR_ALONE && (category == null || c.category().equals(category)))
            .max(Comparator.comparingDouble(c -> c.similarity() + 0.5 * Math.min(c.shared(), 2)));
    }

    public static boolean strong(IndicatorRef i) {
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
        return new Assessment(known, match.map(c -> new CampaignMatch(c.id(), c.name(), c.status(), round(c.similarity()), c.shared(), c.reports(), c.otherWords())).orElse(null), match.map(Candidate::category).orElse(null), library);
    }

    private static int words(String text, int indicators) {
        return text.strip().split("\\s+").length - indicators;
    }

    public static double round(double v) {
        return Math.round(v * 100) / 100.0;
    }

    /** Takes one analysed submission into shared intelligence. Serialised so two similar reports cannot both open a campaign. */
    @Transactional
    public void ingest(Events.SubmissionAnalyzed e) {
        if (!e.contribute() || e.risk().equals("LOW") || e.risk().equals("UNKNOWN")) return;
        long start = System.nanoTime();
        reports.lock();
        String reporter = pseudonym(e.userId());
        var existing = reports.sameAs(reporter, e.contentHash());
        if (existing.isPresent()) {
            var x = existing.get();
            outbox.publish(Events.REPORT_LINKED, new Events.ReportLinked(e.submissionId(), x.campaign(), x.name(), x.status(), true));
            return;
        }
        boolean prose = words(e.text(), e.indicators().size()) >= 4;
        float[] vector = embeddings.embed(e.text());
        String literal = Embeddings.literal(vector);
        var refs = e.indicators().stream().map(i -> new IndicatorRef(i.type(), i.value(), i.display())).toList();
        var match = match(literal, refs, e.category(), prose, prose ? e.scam() : null);
        reports.insert(e.submissionId(), reporter, e.contentHash(), e.text(), e.language(), e.category(), e.risk(), e.score(), e.region(), literal, embeddings.model(), match.map(Candidate::id).orElse(null), match.map(Candidate::similarity).orElse(null), e.at(), false, e.scam(), match.map(Candidate::linkedBy).orElse(null));
        for (IndicatorRef i : refs) {
            UUID indicator = reputation.sight(i, reporter, e.at(), false);
            reports.link(e.submissionId(), indicator);
            reputation.announce(indicator);
        }
        cache.evict("public:");
        UUID campaign = match.map(Candidate::id).orElseGet(() -> open(e, literal, refs, prose));
        if (campaign != null) {
            campaigns.refresh(campaign);
            campaigns.linkOf(campaign, e.submissionId()).ifPresent(l -> outbox.publish(Events.REPORT_LINKED, l));
        }
        metrics.timer("fiq.campaign.processing").record(System.nanoTime() - start, java.util.concurrent.TimeUnit.NANOSECONDS);
    }

    /** Opens a candidate when at least three different people sent something alike that belongs to no campaign yet. */
    private UUID open(Events.SubmissionAnalyzed e, String vector, List<IndicatorRef> refs, boolean prose) {
        List<String> strong = refs.stream().filter(CampaignService::strong).map(i -> i.type() + "|" + i.value()).toList();
        List<ReportRepository.Near> near = reports.unlinkedLike(prose, embeddings.model(), e.category(), vector, SIMILAR_NEW, e.scam(), SAME_DAYS, strong);
        if (near.stream().map(ReportRepository.Near::reporter).distinct().count() < REPORTERS_FOR_CANDIDATE) return null;
        UUID id = UUID.randomUUID();
        String name = refs.stream().filter(CampaignService::strong).map(IndicatorRef::display).findFirst().orElse("#" + id.toString().substring(0, 6).toUpperCase());
        campaigns.create(id, name, e.category());
        List<UUID> ids = near.stream().map(ReportRepository.Near::id).toList();
        reports.join(id, vector, SIMILAR_NEW, strong, ids);
        // The earlier reporters belong to it too: without this they would never hear that it was confirmed.
        for (ReportRepository.Near n : near) if (!n.id().equals(e.submissionId())) outbox.publish(Events.REPORT_LINKED, new Events.ReportLinked(n.id(), id, name, "CANDIDATE", false));
        history.add("CAMPAIGN", id, "OPENED", "system", near.size() + " similar reports");
        return id;
    }

}
