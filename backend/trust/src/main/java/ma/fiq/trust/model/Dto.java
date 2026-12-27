package ma.fiq.trust.model;



import static ma.fiq.common.Limits.*;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import ma.fiq.common.text.Indicators;

public final class Dto {
    private Dto() {}

    public enum Scope { CHECKS, TRANSACTIONS, USAGE }
    public enum Verdict { NO_KNOWN_RISK, CAUTION, HIGH_RISK, CONFIRMED_CAMPAIGN }
    public enum Decision { ALLOW, WARN, HOLD }

    public record CheckRequest(@NotNull Indicators.Type type, @NotBlank @Size(max = INDICATOR_MAX) String value) {}
    /** {@code payers} and {@code banks} are set for UNUSUAL_PAYMENTS only, and are never below three. */
    public record Reason(String code, Integer reports, String campaign, Integer payers, Integer banks) {}
    public record CheckResponse(UUID id, Indicators.Type type, String subject, Verdict verdict, double score, List<Reason> reasons, Instant checkedAt) {}

    public record TransactionRequest(@NotBlank @Size(min = 24, max = RIB_MAX) String beneficiaryRib, @Size(max = PHONE_MAX) String beneficiaryPhone, @Min(1) @Max(10_000_000) int amountMad,
                                     @Schema(description = "Your own opaque reference for the customer who pays. Scrambled on arrival, never shown. It lets fiQ count different people.") @Size(max = TOKEN_MAX) String payerRef) {}
    public record TransactionResponse(UUID id, Decision decision, Verdict verdict, String beneficiary, double score, List<Reason> reasons, String advice, Instant checkedAt) {}

    public record KeyRequest(@NotBlank @Size(min = NAME_MIN, max = NAME_MAX) String name, @NotEmpty Set<Scope> scopes, @Min(1) @Max(365) Integer expiresInDays,
                             @Schema(description = "IP addresses or ranges the key may be used from. Empty: anywhere.") @Size(max = 10) List<@NotBlank @Size(max = 43) String> allowedAddresses) {}
    public record KeyView(UUID id, String name, String prefix, List<Scope> scopes, boolean simulator, Instant createdAt, Instant expiresAt, Instant revokedAt, Instant lastUsedAt, boolean demo, List<String> allowedAddresses) {}
    /** The only moment the secret exists outside the caller's hands. */
    public record NewKey(KeyView key, String secret) {}

    public record DayUsage(LocalDate day, int calls, int flagged) {}
    public record VerdictCount(Verdict verdict, int count) {}
    /** What was stopped before it left, over thirty days. */
    public record Prevented(int held, int warned, long heldAmountMad) {}

    public record Usage(int used, int quota, String plan, Integer averageLatencyMs, List<DayUsage> days, List<VerdictCount> verdicts, Prevented prevented) {}
    public record CheckItem(UUID id, String kind, String subject, Verdict verdict, double score, Integer amountMad, String keyName, boolean demo, Instant at) {}
    public record AuditItem(String action, String actor, String detail, Instant at) {}
    public record QuotaView(int used, int quota) {}

    public enum Outcome { CONTACTED, RECALLED, DISMISSED }
    public record AlertView(UUID id, String subject, Verdict verdict, int payments, long amountMad, Instant lastPaidAt, Outcome outcome, String handledBy, Instant handledAt, boolean demo, Instant createdAt) {}
    public record HandleRequest(@NotNull Outcome outcome) {}
    public record MonthCount(LocalDate month, int payments, int flagged) {}
    /** {@code live} is the part of {@code payments} that did not come from the simulated history. */
    public record Network(int banks, long payments, long warned, long held, long heldAmountMad, int alerts, long live, List<MonthCount> months) {}
}
