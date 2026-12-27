package ma.fiq.intelligence.service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import ma.fiq.common.Limits;
import ma.fiq.common.cache.JsonCache;
import ma.fiq.common.error.ApiException;
import ma.fiq.common.text.Categories;
import ma.fiq.common.web.PageResult;
import ma.fiq.intelligence.model.Dto.*;
import ma.fiq.intelligence.repository.HistoryRepository;
import ma.fiq.intelligence.repository.RadarRepository;
import org.springframework.stereotype.Service;

/** Read side of the radar. Everything here is an aggregate over accepted reports. */
@Service
public class RadarService {
    private final RadarRepository radar;
    private final HistoryRepository history;
    private final JsonCache cache;
    private final ReputationService reputation;

    public RadarService(RadarRepository radar, HistoryRepository history, JsonCache cache, ReputationService reputation) {
        this.radar = radar;
        this.history = history;
        this.cache = cache;
        this.reputation = reputation;
    }

    public Radar radar(int days, Categories category, Source source) {
        return cache.get("public:radar:" + days + ":" + category + ":" + source, Duration.ofSeconds(20), Radar.class, () -> load(days, category, source));
    }

    private Radar load(int days, Categories category, Source source) {
        Bucket bucket = days <= 90 ? Bucket.DAY : days <= 400 ? Bucket.WEEK : Bucket.MONTH;
        String c = category == null ? null : category.name();
        boolean all = source == Source.ALL;
        RadarRepository.Totals t = radar.totals(bucket, days, c, all);
        var regions = radar.regions(bucket, days, c, all);
        var categories = radar.categories(bucket, days, c, all);
        var timeline = radar.timeline(bucket, days, c, all);
        var trending = radar.trending(c, all);
        int active = radar.active(c, all);
        return new Radar(days, bucket, t.reports(), t.demo(), t.reports() - t.demo(), active, regions, categories, timeline, trending, Instant.now());
    }

    public PageResult<CampaignSummary> campaigns(String q, Categories category, CampaignStatus status, int page, int size, boolean moderator) {
        String like = q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        String c = category == null ? null : category.name();
        String s = status == null ? null : status.name();
        long total = radar.count(c, s, moderator, like);
        var items = radar.search(c, s, moderator, like, page, size);
        return new PageResult<>(items, total, page, size);
    }

    public CampaignDetail campaign(UUID id, boolean moderator) {
        RadarRepository.Head h = radar.head(id)
            .filter(x -> moderator || (x.summary().status() != CampaignStatus.REJECTED && x.summary().reporters() >= Limits.K_ANONYMITY)).orElseThrow(ApiException::notFound);
        RadarRepository.Sample sample = radar.sample(id).orElse(new RadarRepository.Sample(null, null));
        // One example per language, the most common first, so people recognise the scam in the words they received.
        var tellings = radar.tellings(id);
        var regions = radar.regionsOf(id);
        var timeline = radar.timelineOf(id, h.summary().firstSeen(), h.summary().lastSeen());
        return new CampaignDetail(h.summary(), h.description(), sample.text(), sample.language(), tellings, regions, timeline, reputation.ofCampaign(id), history("CAMPAIGN", id, moderator));
    }

    /** Only moderators see who decided and what they wrote. */
    public List<HistoryItem> history(String type, UUID id, boolean moderator) {
        return new ArrayList<>(history.latest(type, id).stream().map(h -> moderator ? h : new HistoryItem(h.targetType(), h.targetId(), h.action(), null, null, h.at())).toList());
    }
}
