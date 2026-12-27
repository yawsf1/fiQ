package ma.fiq.account.model;



import static ma.fiq.common.Limits.*;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import ma.fiq.common.Region;

public final class Dto {
    private Dto() {}

    public enum OrgRole { OWNER, ADMIN, ANALYST, DEVELOPER, VIEWER }
    public enum Sector { BANK, FINTECH, COMMERCE, TELECOM, PUBLIC, OTHER }
    public enum ShareLevel { NONE, SUMMARY, FULL }
    public enum OwnerType { USER, ORG }
    public enum PlanCode { FREE, FAMILY, SANDBOX, STARTER, BUSINESS, ENTERPRISE }
    public enum DemoMethod { APPROVED, DECLINED, INSUFFICIENT_FUNDS }

    public record Profile(UUID userId, String email, String name, String language, String theme, Region region, boolean contribute, boolean emailAlerts, boolean campaignAlerts) {}
    public record ProfileRequest(@NotBlank @Size(min = NAME_MIN, max = NAME_MAX) String name, @NotNull @Pattern(regexp = "en|fr|ar|ary") String language,
                                 @NotNull @Pattern(regexp = "system|light|dark") String theme, Region region, boolean contribute, boolean emailAlerts, boolean campaignAlerts) {}

    public record OrgRequest(@NotBlank @Size(min = NAME_MIN, max = NAME_MAX) String name, @NotNull Sector sector) {}
    public record OrgView(UUID id, String name, Sector sector, OrgRole role, String plan, int members, int seats, boolean demo) {}
    public record Member(UUID userId, String name, String email, OrgRole role, Instant joinedAt) {}
    public record RoleRequest(@NotNull OrgRole role) {}
    public record OrgInviteRequest(@NotBlank @Email @Size(max = EMAIL_MAX) String email, @NotNull OrgRole role) {}
    public record Invitation(UUID id, String kind, String targetName, String email, String role, String invitedBy, Instant expiresAt) {}
    public record AuditView(String action, String actor, String detail, Instant at) {}

    public record FamilyRequest(@NotBlank @Size(min = NAME_MIN, max = NAME_MAX) String name) {}
    public record FamilyInviteRequest(@NotBlank @Email @Size(max = EMAIL_MAX) String email) {}
    public record FamilyMember(UUID userId, String name, boolean owner, ShareLevel shareLevel, boolean receiveAlerts) {}
    public record FamilyAlert(UUID id, String memberName, UUID memberId, String risk, String category, String message, boolean manual, Instant at) {}
    public record FamilyView(UUID id, String name, UUID ownerId, int seats, List<FamilyMember> members, List<Invitation> invitations, List<FamilyAlert> alerts) {}
    public record ConsentRequest(@NotNull ShareLevel shareLevel, boolean receiveAlerts) {}
    public record ShareRequest(@NotNull UUID submissionId, boolean includeMessage) {}

    public record Plan(PlanCode code, OwnerType audience, int priceMad, boolean custom, int dailyChecks, int familySeats, int orgSeats, int monthlyCalls) {}
    public record CheckoutRequest(@NotNull PlanCode plan, UUID orgId, @NotBlank @Size(min = 8, max = 64) String idempotencyKey) {}
    public record ConfirmRequest(@NotNull DemoMethod method) {}
    public record PaymentView(UUID id, PlanCode plan, String reason, int amountMad, String status, String method, String failureCode, String invoiceNumber, Instant createdAt, Instant settledAt) {}
    public record SubscriptionView(UUID id, PlanCode plan, PlanCode nextPlan, String status, Instant currentPeriodEnd) {}
    public record Billing(Plan plan, SubscriptionView subscription, List<PaymentView> payments) {}
    public record Entitlements(String plan, int dailyChecks, int familySeats, int orgSeats, int monthlyCalls) {}
    public record Membership(OrgRole role, String orgName, Entitlements entitlements) {}
    public record AdminOrg(UUID id, String name, String sector, String plan, int members, boolean demo) {}
    public record Contribution(String region, boolean contribute) {}
    /** Somebody to notify. No address means that they did not want emails. */
    public record Receiver(UUID id, String email, String language) {}
    public record Overview(Profile profile, List<OrgView> organizations, Entitlements entitlements, UUID familyId, int pendingInvitations) {}
}
