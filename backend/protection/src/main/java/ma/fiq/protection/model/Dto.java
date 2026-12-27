package ma.fiq.protection.model;



import static ma.fiq.common.Limits.*;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class Dto {
    private Dto() {}

    /** Order matters: the first steps are the ones that can still stop the loss. */
    public enum Scenario {
        MONEY_SENT(List.of("CALL_BANK_NOW", "ASK_RECALL", "KEEP_PROOF", "BLOCK_CONTACT", "FILE_COMPLAINT", "REPORT_ONLINE", "BEWARE_RECOVERY")),
        BANK_DETAILS_SHARED(List.of("BLOCK_CARD", "CHANGE_BANK_PASSWORD", "WATCH_STATEMENTS", "KEEP_PROOF", "FILE_COMPLAINT", "BEWARE_RECOVERY")),
        CODE_SHARED(List.of("RECOVER_ACCOUNT", "LOG_OUT_DEVICES", "CALL_BANK_NOW", "ENABLE_2FA", "WARN_CONTACTS", "KEEP_PROOF")),
        LINK_OPENED(List.of("CLOSE_PAGE", "CHANGE_PASSWORDS", "CHECK_DOWNLOADS", "UPDATE_DEVICE", "KEEP_PROOF")),
        FILE_DOWNLOADED(List.of("DISCONNECT", "REMOVE_APP", "SCAN_DEVICE", "CHANGE_PASSWORDS", "CALL_BANK_NOW", "KEEP_PROOF")),
        PERSONAL_DATA_SHARED(List.of("LIST_DATA", "WATCH_STATEMENTS", "CHANGE_PASSWORDS", "REPORT_CNDP", "FILE_COMPLAINT", "BEWARE_RECOVERY")),
        CONTACTED_SUSPECT(List.of("STOP_REPLYING", "BLOCK_CONTACT", "KEEP_PROOF", "WARN_CONTACTS"));

        public final List<String> steps;

        Scenario(List<String> steps) {
            this.steps = steps;
        }
    }

    public enum EvidenceType { TRANSACTION, MESSAGE, PHONE, LINK, ACCOUNT, SCREENSHOT, OTHER }

    public record IncidentRequest(@NotNull Scenario scenario, @PastOrPresent Instant occurredAt, @Min(0) @Max(100_000_000) Integer amountMad, UUID submissionId) {}
    public record IncidentUpdate(@PastOrPresent Instant occurredAt, @Min(0) @Max(100_000_000) Integer amountMad, @Size(max = MESSAGE_MAX) String notes) {}
    public record StepRequest(boolean done) {}
    public record EvidenceRequest(@NotNull EvidenceType type, @NotBlank @Size(max = NOTE_MAX) String detail, @PastOrPresent Instant happenedAt) {}

    public record Step(String code, String title, String detail, boolean urgent, boolean done) {}
    public record Evidence(UUID id, EvidenceType type, String detail, Instant happenedAt) {}
    public record IncidentSummary(UUID id, Scenario scenario, String status, int stepsDone, int stepsTotal, Instant createdAt) {}
    public record IncidentView(UUID id, Scenario scenario, String status, Instant occurredAt, Integer amountMad, String notes, UUID submissionId, List<Step> steps, List<Evidence> evidence, Instant createdAt) {}
    public record PlanPreview(Scenario scenario, List<Step> steps) {}

    public record NotificationView(UUID id, String template, String category, Map<String, String> params, String link, boolean read, Instant at) {}
    public record Inbox(List<NotificationView> items, int unread) {}
}
