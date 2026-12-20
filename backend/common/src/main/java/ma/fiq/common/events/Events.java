package ma.fiq.common.events;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Event contracts shared by producers and consumers. Documented in docs/events.md. */
public final class Events {
    private Events() {}

    public static final String USER_REGISTERED = "identity.user-registered.v1";
    public static final String NOTIFY = "notification.requested.v1";
    public static final String SUBMISSION_RECEIVED = "submission.received.v1";
    public static final String SUBMISSION_ANALYZED = "submission.analyzed.v1";
    public static final String REPORT_LINKED = "intelligence.report-linked.v1";
    public static final String CAMPAIGN_CHANGED = "intelligence.campaign-changed.v1";
    public static final String INDICATOR_CHANGED = "intelligence.indicator-changed.v1";
    public static final String PAYMENTS_AT_RISK = "trust.payments-at-risk.v1";
    public static final String REPORTERS_ALERTED = "submission.campaign-verified.v1";
    public static final String ENTITLEMENTS_CHANGED = "billing.entitlements-changed.v1";
    public static final String PAYMENT_PROCESSING = "billing.payment-processing.v1";

    public record UserRegistered(UUID userId, String email, String name, String language) {}

    /** In-app when {@code userId} is set, email when {@code email} is set. */
    public record Notify(UUID userId, String email, String language, String template, String category, Map<String, String> params, String link) {}

    public record SubmissionReceived(UUID submissionId) {}

    public record IndicatorRef(String type, String value, String display) {}

    /** @param scam which known scam it is, a family of scams.txt, or null when fiQ is not sure */
    public record SubmissionAnalyzed(UUID submissionId, UUID userId, String kind, String contentHash, String text, String language, String category,
                                     String risk, double score, String region, List<IndicatorRef> indicators, boolean contribute, Instant at, Instant submittedAt, String scam) {}

    public record ReportLinked(UUID submissionId, UUID campaignId, String campaignName, String campaignStatus, boolean duplicate) {}

    public record CampaignChanged(UUID campaignId, String name, String category, String status) {}

    /** Emitted by the submission service, the only one that can map a campaign back to user ids. */
    public record CampaignVerified(UUID campaignId, String name, List<UUID> reporterIds) {}

    public record IndicatorChanged(UUID indicatorId, String type, String value, String display) {}

    /** A bank's customers already paid an account that has since become dangerous. */
    public record PaymentsAtRisk(UUID orgId, String subject, int payments, long amountMad) {}

    public record EntitlementsChanged(String ownerType, UUID ownerId, String plan) {}

    public record PaymentProcessing(UUID paymentId) {}
}
