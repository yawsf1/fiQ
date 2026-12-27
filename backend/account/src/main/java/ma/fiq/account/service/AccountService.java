package ma.fiq.account.service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import ma.fiq.account.model.Dto.*;
import ma.fiq.account.repository.FamilyRepository;
import ma.fiq.account.repository.InvitationRepository;
import ma.fiq.account.repository.OrganizationRepository;
import ma.fiq.account.repository.ProfileRepository;
import ma.fiq.common.error.ApiException;
import ma.fiq.common.error.ErrorCode;
import ma.fiq.common.events.Events;
import ma.fiq.common.events.Outbox;
import ma.fiq.common.security.Actor;
import ma.fiq.common.security.Hashes;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Profiles, organizations and invitations. */
@Service
public class AccountService {
    private final ProfileRepository profiles;
    private final FamilyRepository families;
    private final InvitationRepository invitations;
    private final OrganizationRepository organizations;
    private final Outbox outbox;
    private final BillingService billing;
    private final String appUrl;

    public AccountService(ProfileRepository profiles, FamilyRepository families, InvitationRepository invitations, OrganizationRepository organizations, Outbox outbox, BillingService billing, @Value("${fiq.app-url}") String appUrl) {
        this.profiles = profiles;
        this.families = families;
        this.invitations = invitations;
        this.organizations = organizations;
        this.outbox = outbox;
        this.billing = billing;
        this.appUrl = appUrl;
    }

    // ---- profile ----------------------------------------------------------------------------------------------------

    @Transactional
    public void createProfile(UUID id, String email, String name, String language) {
        profiles.create(id, email, name, language);
    }

    /** The profile normally arrives by event; creating it on first read closes the gap if the user is faster than the broker. */
    @Transactional
    public Profile profile(Actor a) {
        return profiles.find(a.id()).orElseGet(() -> {
            createProfile(a.id(), a.email(), a.name(), "fr");
            return profiles.get(a.id());
        });
    }

    @Transactional
    public Profile updateProfile(Actor a, ProfileRequest r) {
        profile(a);
        profiles.update(a.id(), r);
        return profile(a);
    }

    @Transactional
    public Overview overview(Actor a) {
        Profile p = profile(a);
        UUID family = families.familyOf(a.id()).orElse(null);
        int pending = invitations.countFor(a.email());
        return new Overview(p, organizations(a.id()), billing.entitlements(OwnerType.USER, a.id()), family, pending);
    }

    // ---- organizations ----------------------------------------------------------------------------------------------

    public List<OrgView> organizations(UUID userId) {
        return organizations.of(userId);
    }

    public OrgRole roleOf(UUID orgId, UUID userId) {
        return organizations.roleOf(orgId, userId).orElse(null);
    }

    /** Non-members get 404, so organization ids cannot be probed. */
    public OrgRole require(UUID orgId, UUID userId, Set<OrgRole> allowed) {
        OrgRole role = roleOf(orgId, userId);
        if (role == null) throw ApiException.notFound();
        if (!allowed.contains(role)) throw new ApiException(ErrorCode.ACCESS_DENIED);
        return role;
    }

    public static final Set<OrgRole> ANY = Set.of(OrgRole.values());
    public static final Set<OrgRole> MANAGERS = Set.of(OrgRole.OWNER, OrgRole.ADMIN);

    @Transactional
    public OrgView createOrganization(Actor a, OrgRequest r) {
        profile(a);
        int owned = organizations.countOwned(a.id());
        if (owned >= 5) throw new ApiException(ErrorCode.PLAN_LIMIT);
        UUID id = UUID.randomUUID();
        organizations.create(id, r.name().strip(), r.sector());
        organizations.addOwner(id, a.id());
        audit(id, a.id(), "ORG_CREATED", r.name());
        return organizations(a.id()).stream().filter(o -> o.id().equals(id)).findFirst().orElseThrow();
    }

    @Transactional
    public void updateOrganization(Actor a, UUID orgId, OrgRequest r) {
        require(orgId, a.id(), MANAGERS);
        organizations.update(orgId, r.name().strip(), r.sector());
        audit(orgId, a.id(), "ORG_UPDATED", r.name());
    }

    public List<Member> members(Actor a, UUID orgId) {
        require(orgId, a.id(), ANY);
        return organizations.members(orgId);
    }

    @Transactional
    public void changeRole(Actor a, UUID orgId, UUID memberId, OrgRole role) {
        OrgRole mine = requireOver(a, orgId, memberId);
        if (role == OrgRole.OWNER && mine != OrgRole.OWNER) throw new ApiException(ErrorCode.ACCESS_DENIED);
        if (role != OrgRole.OWNER) keepAnOwner(orgId, memberId);
        organizations.changeRole(orgId, memberId, role);
        audit(orgId, a.id(), "ROLE_CHANGED", nameOf(memberId) + " → " + role);
    }

    @Transactional
    public void removeMember(Actor a, UUID orgId, UUID memberId) {
        lock(orgId); // two owners leaving at once must not both succeed
        if (a.id().equals(memberId)) require(orgId, a.id(), ANY);
        else requireOver(a, orgId, memberId);
        keepAnOwner(orgId, memberId);
        organizations.removeMember(orgId, memberId);
        audit(orgId, a.id(), "MEMBER_REMOVED", nameOf(memberId));
    }

    /** Admins manage everyone except owners; only owners manage owners. */
    private OrgRole requireOver(Actor a, UUID orgId, UUID memberId) {
        lock(orgId);
        OrgRole mine = require(orgId, a.id(), MANAGERS);
        OrgRole theirs = roleOf(orgId, memberId);
        if (theirs == null) throw ApiException.notFound();
        if (theirs == OrgRole.OWNER && mine != OrgRole.OWNER) throw new ApiException(ErrorCode.ACCESS_DENIED);
        return mine;
    }

    private void lock(UUID orgId) {
        organizations.lock(orgId).orElseThrow(ApiException::notFound);
    }

    private String nameOf(UUID userId) {
        return profiles.nameOf(userId).orElse("?");
    }

    private void keepAnOwner(UUID orgId, UUID leaving) {
        boolean another = organizations.hasOtherOwner(orgId, leaving);
        if (!another) throw new ApiException(ErrorCode.LAST_OWNER);
    }

    @Transactional
    public void inviteToOrganization(Actor a, UUID orgId, OrgInviteRequest r) {
        OrgRole mine = require(orgId, a.id(), MANAGERS);
        if (r.role() == OrgRole.OWNER && mine != OrgRole.OWNER) throw new ApiException(ErrorCode.ACCESS_DENIED);
        lock(orgId);
        int used = organizations.seatsTaken(orgId);
        int seats = billing.entitlements(OwnerType.ORG, orgId).orgSeats();
        if (used >= seats) throw new ApiException(ErrorCode.PLAN_LIMIT, Map.of("limit", seats));
        String name = organizations.nameOf(orgId);
        invite(a, "ORG", orgId, name, r.email(), r.role().name());
        audit(orgId, a.id(), "MEMBER_INVITED", r.role().name());
    }

    public List<AuditView> audit(Actor a, UUID orgId) {
        require(orgId, a.id(), MANAGERS);
        return organizations.audit(orgId);
    }

    public void audit(UUID orgId, UUID actor, String action, String detail) {
        organizations.addAudit(orgId, actor, action, detail);
    }

    // ---- invitations (organizations and families) -------------------------------------------------------------------

    public void invite(Actor a, String kind, UUID targetId, String targetName, String rawEmail, String role) {
        String email = rawEmail.strip().toLowerCase(Locale.ROOT);
        boolean member = invitations.alreadyMember(kind, targetId, email);
        if (member) throw new ApiException(ErrorCode.ALREADY_MEMBER);
        invitations.revokePrevious(kind, targetId, email);
        String token = Hashes.randomToken();
        invitations.create(kind, targetId, email, role, Hashes.sha256(token), a.id(), Instant.now().plus(Duration.ofDays(7)));
        ProfileRepository.Target existing = profiles.target(email).orElse(new ProfileRepository.Target(null, profile(a).language()));
        outbox.publish(Events.NOTIFY, new Events.Notify(existing.userId(), email, existing.language(), kind.equals("ORG") ? "org-invitation" : "family-invitation", "INVITATION",
            Map.of("inviter", a.name(), "target", targetName), appUrl + "/invitations?token=" + token));
    }

    public List<Invitation> pendingFor(Actor a) {
        return invitations.pendingFor(a.email());
    }

    public List<Invitation> pendingOf(String kind, UUID targetId) {
        return invitations.pendingOf(kind, targetId);
    }

    public List<Invitation> orgInvitations(Actor a, UUID orgId) {
        require(orgId, a.id(), MANAGERS);
        return pendingOf("ORG", orgId);
    }

    @Transactional
    public void revokeOrgInvitation(Actor a, UUID orgId, UUID invitationId) {
        require(orgId, a.id(), MANAGERS);
        int n = invitations.revokeForOrganization(invitationId, orgId);
        if (n == 0) throw ApiException.notFound();
        audit(orgId, a.id(), "INVITATION_REVOKED", null);
    }

    /** Only the mailbox that was invited can answer, whoever holds the link. */
    @Transactional
    public void answer(Actor a, UUID invitationId, boolean accept) {
        profile(a);
        InvitationRepository.Answered i = invitations.answer(invitationId, a.email(), accept).orElseThrow(() -> new ApiException(ErrorCode.INVALID_TOKEN));
        if (!accept) return;
        if (i.kind().equals("ORG")) {
            organizations.addMember(i.target(), a.id(), i.role());
            audit(i.target(), a.id(), "MEMBER_JOINED", i.role());
        } else {
            boolean elsewhere = families.hasFamily(a.id());
            if (elsewhere) throw new ApiException(ErrorCode.ALREADY_MEMBER);
            families.addMember(i.target(), a.id());
        }
    }

    public List<AdminOrg> allOrganizations() {
        return organizations.all();
    }

    public void deleteDemoOrganization(UUID id) {
        if (organizations.deleteDemo(id) == 0) throw ApiException.notFound();
    }

    public Contribution contribution(UUID id) {
        return profiles.contribution(id).orElse(new Contribution(null, true));
    }

    public Membership membership(UUID orgId, UUID userId) {
        OrgRole role = roleOf(orgId, userId);
        if (role == null) throw ApiException.notFound();
        return new Membership(role, organizations.nameOf(orgId), billing.entitlements(OwnerType.ORG, orgId));
    }

    // ---- alerts from other services ---------------------------------------------------------------------------------

    public void onPaymentsAtRisk(Events.PaymentsAtRisk e) {
        List<Receiver> receivers = profiles.staffOf(e.orgId());
        for (Receiver r : receivers) {
            outbox.publish(Events.NOTIFY, new Events.Notify(r.id(), r.email(), r.language(), "payments-at-risk", "ORGANIZATION", Map.of("indicator", e.subject(), "target", String.valueOf(e.payments())), "/org/" + e.orgId() + "/alerts"));
        }
    }

    /** Tells reporters only if they asked for campaign alerts; preferences live here. */
    public void onCampaignVerified(Events.CampaignVerified e) {
        if (e.reporterIds().isEmpty()) return;
        List<Receiver> receivers = profiles.wantingCampaignAlerts(e.reporterIds());
        for (Receiver r : receivers) {
            outbox.publish(Events.NOTIFY, new Events.Notify(r.id(), r.email(), r.language(), "campaign-verified", "CAMPAIGN", Map.of("campaign", e.name()), "/radar/" + e.campaignId()));
        }
    }
}
