package ma.fiq.intelligence.model;



import static ma.fiq.common.Limits.*;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import ma.fiq.common.Region;
import ma.fiq.common.text.Categories;
import ma.fiq.common.text.Indicators;

public final class Dto {
    private Dto() {}

    public enum CampaignStatus { CANDIDATE, VERIFIED, REJECTED }
    public enum Activity { ACTIVE, COOLING, DORMANT }
    public enum IndicatorStatus { REPORTED, CONFIRMED, CLEARED }
    public enum Stance { CONFIRM, DISPUTE }
    public enum Source { ALL, COMMUNITY }
    public enum Bucket { DAY, WEEK, MONTH }

    public record IndicatorRef(String type, String value, String display) {}
    /** @param scam which known scam the message tells, or null when the caller is not sure */
    public record AssessRequest(String text, List<IndicatorRef> indicators, String scam) {}
    public record IndicatorResult(UUID id, Indicators.Type type, String display, double reputation, int reports, int independentReporters, IndicatorStatus status) {}
    public record CampaignMatch(UUID id, String name, CampaignStatus status, double similarity, int sharedIndicators, int reports, boolean otherWords) {}
    /** The closest entry of fiQ's library of known scams; written by fiQ, not reported by people. */
    public record KnownScam(String family, String category, double similarity) {}
    public record Assessment(List<IndicatorResult> indicators, CampaignMatch campaign, String campaignCategory, KnownScam knownScam) {}

    /** Counts are null when fewer than three independent people reported, so nobody can be singled out. */
    public record RegionCount(Region region, Integer reports, Integer reporters, Categories topCategory, boolean suppressed) {}
    public record CategoryCount(Categories category, int reports) {}
    public record DayCount(LocalDate day, int reports) {}
    public record CampaignSummary(UUID id, String name, Categories category, CampaignStatus status, Activity activity, double confidence, int reports, int reporters, int recent, Integer change, Instant firstSeen, Instant lastSeen, boolean demo, String scam) {}
    /** {@code timeline} holds one entry per {@code bucket}; its day is the first of that bucket. */
    public record Radar(int days, Bucket bucket, int reports, int demoReports, int communityReports, int activeCampaigns, List<RegionCount> regions, List<CategoryCount> categories, List<DayCount> timeline, List<CampaignSummary> trending, Instant generatedAt) {}
    public record HistoryItem(String targetType, UUID targetId, String action, String actor, String note, Instant at) {}
    /** One way the scam was told. Numbers and links are partly hidden. */
    public record Telling(String language, String text, int reports) {}
    public record CampaignDetail(CampaignSummary campaign, String description, String sample, String sampleLanguage, List<Telling> tellings, List<RegionCount> regions, List<DayCount> timeline, List<IndicatorResult> indicators, List<HistoryItem> history) {}

    public record IndicatorLookup(Indicators.Type type, String display, IndicatorResult known, Stance myStance) {}
    public record IndicatorReportRequest(@NotNull Indicators.Type type, @NotBlank @Size(max = INDICATOR_MAX) String value) {}
    public record StanceRequest(@NotNull Stance stance, @Size(max = NOTE_MAX) String reason) {}

    public record ModerationRequest(@NotBlank @Size(max = NOTE_MAX) String note) {}
    public record CampaignEditRequest(@NotBlank @Size(min = NAME_MIN, max = NAME_MAX) String name, @Size(max = NOTE_MAX) String description, @NotNull Categories category) {}
    public record ReportItem(UUID id, String text, String language, Categories category, String risk, double score, Region region, UUID campaignId, String campaignName, Double similarity, String status, boolean demo, Instant at, String scam, String linkedBy) {}
    public record DisputeItem(UUID id, IndicatorResult indicator, String reason, boolean demo, Instant at) {}
    public record Queue(int candidates, int disputes, int reports24h) {}
}
