package ma.fiq.account;

import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import ma.fiq.account.Dto.*;
import ma.fiq.common.error.ApiException;
import ma.fiq.common.security.Actor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
class AccountController {
    private final AccountService accounts;
    private final FamilyService families;
    private final BillingService billing;
    private final JdbcClient jdbc;

    AccountController(AccountService accounts, FamilyService families, BillingService billing, JdbcClient jdbc) {
        this.accounts = accounts;
        this.families = families;
        this.billing = billing;
        this.jdbc = jdbc;
    }

    @GetMapping("/api/v1/account/overview")
    Overview overview() {
        return accounts.overview(Actor.current());
    }

    @PutMapping("/api/v1/account/profile")
    Profile update(@Valid @RequestBody ProfileRequest r) {
        return accounts.updateProfile(Actor.current(), r);
    }

    // organizations
    @GetMapping("/api/v1/orgs")
    List<OrgView> orgs() {
        return accounts.organizations(Actor.current().id());
    }

    @PostMapping("/api/v1/orgs")
    @ResponseStatus(HttpStatus.CREATED)
    OrgView createOrg(@Valid @RequestBody OrgRequest r) {
        return accounts.createOrganization(Actor.current(), r);
    }

    @PutMapping("/api/v1/orgs/{orgId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void updateOrg(@PathVariable UUID orgId, @Valid @RequestBody OrgRequest r) {
        accounts.updateOrganization(Actor.current(), orgId, r);
    }

    @GetMapping("/api/v1/orgs/{orgId}/members")
    List<Member> members(@PathVariable UUID orgId) {
        return accounts.members(Actor.current(), orgId);
    }

    @PutMapping("/api/v1/orgs/{orgId}/members/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void role(@PathVariable UUID orgId, @PathVariable UUID userId, @Valid @RequestBody RoleRequest r) {
        accounts.changeRole(Actor.current(), orgId, userId, r.role());
    }

    @DeleteMapping("/api/v1/orgs/{orgId}/members/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void removeMember(@PathVariable UUID orgId, @PathVariable UUID userId) {
        accounts.removeMember(Actor.current(), orgId, userId);
    }

    @GetMapping("/api/v1/orgs/{orgId}/invitations")
    List<Invitation> orgInvitations(@PathVariable UUID orgId) {
        return accounts.orgInvitations(Actor.current(), orgId);
    }

    @PostMapping("/api/v1/orgs/{orgId}/invitations")
    @ResponseStatus(HttpStatus.CREATED)
    void inviteOrg(@PathVariable UUID orgId, @Valid @RequestBody OrgInviteRequest r) {
        accounts.inviteToOrganization(Actor.current(), orgId, r);
    }

    @DeleteMapping("/api/v1/orgs/{orgId}/invitations/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void revokeOrgInvite(@PathVariable UUID orgId, @PathVariable UUID id) {
        accounts.revokeOrgInvitation(Actor.current(), orgId, id);
    }

    @GetMapping("/api/v1/orgs/{orgId}/audit")
    List<AuditView> audit(@PathVariable UUID orgId) {
        return accounts.audit(Actor.current(), orgId);
    }

    // invitations
    @GetMapping("/api/v1/invitations")
    List<Invitation> invitations() {
        return accounts.pendingFor(Actor.current());
    }

    @PostMapping("/api/v1/invitations/{id}/accept")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void accept(@PathVariable UUID id) {
        accounts.answer(Actor.current(), id, true);
    }

    @PostMapping("/api/v1/invitations/{id}/decline")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void decline(@PathVariable UUID id) {
        accounts.answer(Actor.current(), id, false);
    }

    // family
    @GetMapping("/api/v1/family")
    FamilyView family() {
        return families.view(Actor.current());
    }

    @PostMapping("/api/v1/family")
    @ResponseStatus(HttpStatus.CREATED)
    FamilyView createFamily(@Valid @RequestBody FamilyRequest r) {
        return families.create(Actor.current(), r);
    }

    @PostMapping("/api/v1/family/invitations")
    @ResponseStatus(HttpStatus.CREATED)
    void inviteFamily(@Valid @RequestBody FamilyInviteRequest r) {
        families.invite(Actor.current(), r);
    }

    @DeleteMapping("/api/v1/family/invitations/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void revokeFamilyInvite(@PathVariable UUID id) {
        families.revokeInvitation(Actor.current(), id);
    }

    @PutMapping("/api/v1/family/consent")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void consent(@Valid @RequestBody ConsentRequest r) {
        families.consent(Actor.current(), r);
    }

    @PostMapping("/api/v1/family/alerts")
    @ResponseStatus(HttpStatus.CREATED)
    void share(@Valid @RequestBody ShareRequest r) {
        families.share(Actor.current(), r);
    }

    @DeleteMapping("/api/v1/family/members/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void removeFamilyMember(@PathVariable UUID userId) {
        families.remove(Actor.current(), userId);
    }

    // billing
    @GetMapping("/api/v1/public/plans")
    List<Plan> plans() {
        return billing.plans();
    }

    /** Reading billing needs membership; spending needs the OWNER role. */
    private OwnerType authorize(UUID orgId, boolean write) {
        if (orgId == null) return OwnerType.USER;
        accounts.require(orgId, Actor.current().id(), write ? java.util.Set.of(OrgRole.OWNER) : AccountService.MANAGERS);
        return OwnerType.ORG;
    }

    private static UUID owner(UUID orgId) {
        return orgId == null ? Actor.current().id() : orgId;
    }

    @GetMapping("/api/v1/billing")
    Billing billing(@RequestParam(required = false) UUID orgId) {
        return billing.billing(authorize(orgId, false), owner(orgId));
    }

    @PostMapping("/api/v1/billing/checkout")
    @ResponseStatus(HttpStatus.CREATED)
    PaymentView checkout(@Valid @RequestBody CheckoutRequest r) {
        return billing.checkout(Actor.current(), authorize(r.orgId(), true), owner(r.orgId()), r);
    }

    private void authorizePayment(UUID id, boolean write) {
        var p = billing.find(id, false);
        if (p.type() == OwnerType.ORG) authorize(p.owner(), write);
        else if (!p.owner().equals(Actor.current().id())) throw ApiException.notFound();
    }

    @GetMapping("/api/v1/billing/payments/{id}")
    PaymentView payment(@PathVariable UUID id) {
        authorizePayment(id, false);
        return billing.find(id, false).payment();
    }

    @PostMapping("/api/v1/billing/payments/{id}/confirm")
    PaymentView confirm(@PathVariable UUID id, @Valid @RequestBody ConfirmRequest r) {
        authorizePayment(id, true);
        return billing.confirm(id, r.method());
    }

    @PostMapping("/api/v1/billing/payments/{id}/cancel")
    PaymentView cancelPayment(@PathVariable UUID id) {
        authorizePayment(id, true);
        return billing.cancelPayment(id);
    }

    @PostMapping("/api/v1/billing/payments/{id}/refund")
    PaymentView refund(@PathVariable UUID id) {
        authorizePayment(id, true);
        return billing.refund(id);
    }

    @PostMapping("/api/v1/billing/subscription/{action}")
    Billing subscription(@PathVariable String action, @RequestParam(required = false) UUID orgId, @RequestParam(required = false) PlanCode plan) {
        OwnerType type = authorize(orgId, true);
        UUID owner = owner(orgId);
        switch (action) {
            case "cancel" -> billing.cancel(type, owner);
            case "resume" -> billing.resume(type, owner);
            case "simulate-renewal" -> billing.simulateRenewal(type, owner);
            case "downgrade" -> {
                if (plan == null) throw ApiException.field("plan", "REQUIRED", "validation.required", Map.of());
                billing.downgrade(type, owner, plan);
            }
            default -> throw ApiException.notFound();
        }
        return billing.billing(type, owner);
    }

    // administration
    record AdminOrg(UUID id, String name, String sector, String plan, int members, boolean demo) {}

    @GetMapping("/api/v1/admin/organizations")
    @PreAuthorize("hasRole('ADMIN')")
    List<AdminOrg> adminOrgs() {
        return jdbc.sql("""
            select o.id, o.name, o.sector, coalesce(s.plan, 'SANDBOX'), (select count(*) from org_member m where m.org_id = o.id), o.demo
            from organization o left join subscription s on s.owner_type = 'ORG' and s.owner_id = o.id and s.status <> 'ENDED' order by o.created_at desc limit 200""")
            .query((r, n) -> new AdminOrg(r.getObject(1, UUID.class), r.getString(2), r.getString(3), r.getString(4), r.getInt(5), r.getBoolean(6))).list();
    }

    @DeleteMapping("/api/v1/admin/organizations/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteDemoOrg(@PathVariable UUID id) {
        if (jdbc.sql("delete from organization where id = ? and demo").param(id).update() == 0) throw ApiException.notFound();
    }

    // internal
    @GetMapping("/internal/users/{id}/entitlements")
    Entitlements userEntitlements(@PathVariable UUID id) {
        return billing.entitlements(OwnerType.USER, id);
    }

    @GetMapping("/internal/orgs/{id}/entitlements")
    Entitlements orgEntitlements(@PathVariable UUID id) {
        return billing.entitlements(OwnerType.ORG, id);
    }

    record Contribution(String region, boolean contribute) {}

    @GetMapping("/internal/users/{id}/contribution")
    Contribution contribution(@PathVariable UUID id) {
        return jdbc.sql("select region, contribute from profile where user_id = ?").param(id).query((r, n) -> new Contribution(r.getString(1), r.getBoolean(2))).optional().orElse(new Contribution(null, true));
    }

    @GetMapping("/internal/orgs/{id}/members/{userId}")
    Membership membership(@PathVariable UUID id, @PathVariable UUID userId) {
        OrgRole role = accounts.roleOf(id, userId);
        if (role == null) throw ApiException.notFound();
        String name = jdbc.sql("select name from organization where id = ?").param(id).query(String.class).single();
        return new Membership(role, name, billing.entitlements(OwnerType.ORG, id));
    }
}
