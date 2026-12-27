package ma.fiq.submission.model;


import static ma.fiq.common.Limits.*;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import ma.fiq.common.text.Indicators;

public final class Dto {
    private Dto() {}

    public enum Kind { TEXT, URL, PHONE, RIB, IMAGE, VOICE }
    public enum Status { RECEIVED, ANALYZING, NEEDS_INPUT, COMPLETED, FAILED }
    public enum Risk { LOW, UNKNOWN, ELEVATED, HIGH, CONFIRMED_CAMPAIGN }

    public record TextRequest(@NotBlank @Size(min = MESSAGE_MIN, max = MESSAGE_MAX) String content) {}
    public record UrlRequest(@NotBlank @Size(min = 4, max = URL_MAX) String content) {}
    public record PhoneRequest(@NotBlank @Size(min = 9, max = PHONE_MAX) String content) {}
    public record RibRequest(@NotBlank @Size(min = 24, max = RIB_MAX) String content) {}
    public record QuestionRequest(@NotBlank @Size(max = QUESTION_MAX) String question) {}
    /** For visitors without an account: nothing is stored, so the message travels with the question. */
    public record PublicQuestionRequest(@NotBlank @Size(min = MESSAGE_MIN, max = MESSAGE_MAX) String content, @NotBlank @Size(max = QUESTION_MAX) String question) {}
    /**
     * @param topic which of the checked answers fits; the client holds their wording. UNSURE when none does and no model could help
     * @param text an answer written by the AI model, only for questions no checked answer fits
     * @param scenario the first-aid page for what the person says happened
     */
    public record QuestionAnswer(String topic, String text, String scenario, boolean ai) {}
    public record MediaKind(@NotNull Kind kind) {}

    /** One reason behind the result. {@code code} is translated by the client; {@code excerpt} quotes the message. */
    public record Signal(String code, double weight, Map<String, Object> params, String excerpt) {
        public Signal(String code, double weight, String excerpt) {
            this(code, weight, Map.of(), excerpt);
        }
    }

    public record IndicatorResult(UUID id, Indicators.Type type, String display, double reputation, int reports, int independentReporters, String status) {}
    /** @param otherWords the same scam told differently: a lead, never proof that the same people sent it */
    public record CampaignMatch(UUID id, String name, String status, double similarity, int sharedIndicators, int reports, Boolean otherWords) {}
    /** The closest entry of fiQ\'s library of known scams; written by fiQ, not reported by people. */
    public record KnownScam(String family, String category, double similarity) {}

    /**
     * The three confidence notions are kept apart on purpose: see docs/ai.md.
     *
     * @param scam which known scam it is, a family of scams.txt; null when fiQ is not sure or the message is not suspicious
     */
    public record Analysis(Risk risk, double score, String category, String language, List<Signal> signals, List<IndicatorResult> indicators, CampaignMatch campaign,
                           Double modelConfidence, double indicatorReputation, boolean campaignVerified, String mode, String explanation, List<String> actions,
                           String model, String promptVersion, String scam) {}

    public record SubmissionView(UUID id, Kind kind, String content, Status status, boolean duplicate, Analysis analysis, Instant createdAt, Instant completedAt, boolean demo) {}
    public record SubmissionSummary(UUID id, Kind kind, String preview, Status status, Risk risk, String category, UUID campaignId, String campaignName, boolean duplicate, Instant createdAt) {}
    public record AiProviderHealth(String provider, String model, boolean configured, String circuit, long calls, long failures, long averageLatencyMs, long inputTokens, long outputTokens) {}
    /** What the family service may know about a check before it is shared. */
    public record Shared(UUID userId, String risk, String category, String content) {}
    public record CheckUsage(String plan, int used, int limit, Instant nextAt) {}
    /** Answers given in the last seven days, and how many of them needed a paid call. */
    public record AiSaving(String kind, long answers, long calls, long tokens) {}
    public record AiHealth(boolean available, String mode, List<AiProviderHealth> providers, boolean ocr, boolean transcription, List<AiSaving> savings) {}
    public record AdminSubmission(UUID id, Kind kind, String redacted, Status status, Analysis analysis, Instant createdAt, boolean demo) {}
}
