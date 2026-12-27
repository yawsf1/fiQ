package ma.fiq.account.service;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import ma.fiq.account.model.Dto.*;
import ma.fiq.account.repository.FamilyRepository;
import ma.fiq.account.repository.InvitationRepository;
import ma.fiq.common.client.ServiceClient;
import ma.fiq.common.error.ApiException;
import ma.fiq.common.error.ErrorCode;
import ma.fiq.common.events.Events;
import ma.fiq.common.events.Outbox;
import ma.fiq.common.security.Actor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.HttpClientErrorException;

/**
 * Family Guardian. The protected person is always in control: sharing is off until they turn it on, they can see
 * exactly what was shared, and nobody else can change their setting.
 */
@Service
public class FamilyService {
    private final FamilyRepository families;
    private final InvitationRepository invitations;
    private final AccountService accounts;
    private final BillingService billing;
    private final Outbox outbox;
    private final ServiceClient submissions;
    private final String appUrl;

    public FamilyService(FamilyRepository families, InvitationRepository invitations, AccountService accounts, BillingService billing, Outbox outbox, ServiceClient submissionClient, @Value("${fiq.app-url}") String appUrl) {
        this.families = families;
        this.invitations = invitations;
        this.accounts = accounts;
        this.billing = billing;
        this.outbox = outbox;
        this.submissions = submissionClient;
        this.appUrl = appUrl;
    }

    private FamilyRepository.Family mine(UUID userId) {
        return families.of(userId).orElseThrow(ApiException::notFound);
    }

    private FamilyRepository.Family owned(UUID userId) {
        FamilyRepository.Family f = mine(userId);
        if (!f.ownerId().equals(userId)) throw new ApiException(ErrorCode.ACCESS_DENIED);
        return f;
    }

    @Transactional
    public FamilyView create(Actor a, FamilyRequest r) {
        accounts.profile(a);
        if (families.hasFamily(a.id())) throw new ApiException(ErrorCode.ALREADY_MEMBER);
        UUID id = UUID.randomUUID();
        families.create(id, r.name().strip(), a.id());
        families.addMember(id, a.id());
        return view(a);
    }

    public FamilyView view(Actor a) {
        FamilyRepository.Family f = mine(a.id());
        List<FamilyMember> members = families.members(f.id(), f.ownerId());
        List<FamilyAlert> alerts = families.alerts(f.id());
        return new FamilyView(f.id(), f.name(), f.ownerId(), billing.entitlements(OwnerType.USER, f.ownerId()).familySeats(), members, accounts.pendingOf("FAMILY", f.id()), alerts);
    }

    @Transactional
    public void invite(Actor a, FamilyInviteRequest r) {
        FamilyRepository.Family f = owned(a.id());
        families.lock(f.id());
        int used = families.seatsTaken(f.id());
        int seats = billing.entitlements(OwnerType.USER, f.ownerId()).familySeats();
        if (used >= seats) throw new ApiException(ErrorCode.PLAN_LIMIT, Map.of("limit", seats));
        accounts.invite(a, "FAMILY", f.id(), f.name(), r.email(), null);
    }

    @Transactional
    public void revokeInvitation(Actor a, UUID id) {
        FamilyRepository.Family f = owned(a.id());
        if (invitations.revokeForFamily(id, f.id()) == 0) throw ApiException.notFound();
    }

    /** Consent belongs to the member: there is no parameter for changing someone else's. */
    @Transactional
    public void consent(Actor a, ConsentRequest r) {
        FamilyRepository.Family f = mine(a.id());
        families.consent(a.id(), r.shareLevel(), r.receiveAlerts());
        if (r.shareLevel() != ShareLevel.FULL) {
            families.forgetMessages(f.id(), a.id());
        }
    }

    @Transactional
    public void remove(Actor a, UUID memberId) {
        FamilyRepository.Family f = mine(a.id());
        boolean leaving = a.id().equals(memberId);
        if (!leaving && !f.ownerId().equals(a.id())) throw new ApiException(ErrorCode.ACCESS_DENIED);
        if (memberId.equals(f.ownerId())) {
            invitations.revokeAllOfFamily(f.id());
            families.delete(f.id());
            return;
        }
        if (families.removeMember(f.id(), memberId) == 0) throw ApiException.notFound();
        families.deleteAlerts(f.id(), memberId);
    }

    private record SharedSubmission(UUID userId, String risk, String category, String content) {}

    /** Manual share of one result. Ownership is checked against the submission service, not the request. */
    @Transactional
    public void share(Actor a, ShareRequest r) {
        FamilyRepository.Family f = mine(a.id());
        SharedSubmission s;
        try {
            s = submissions.call(c -> c.get().uri("/internal/submissions/{id}", r.submissionId()).retrieve().body(SharedSubmission.class));
        } catch (HttpClientErrorException.NotFound e) {
            throw ApiException.notFound();
        }
        if (s == null || !a.id().equals(s.userId)) throw ApiException.notFound();
        if (s.risk == null) throw new ApiException(ErrorCode.INVALID_STATE);
        alert(f, a.id(), a.name(), r.submissionId(), s.risk, s.category, r.includeMessage() ? s.content : null, true);
    }

    /** Automatic sharing after analysis, limited to what the member had already consented to when the message came in. */
    @Transactional
    public void onAnalyzed(Events.SubmissionAnalyzed e) {
        if (e.userId() == null || !(e.risk().equals("HIGH") || e.risk().equals("CONFIRMED_CAMPAIGN"))) return;
        families.consentAt(e.userId(), e.submittedAt() == null ? e.at().minusSeconds(60) : e.submittedAt())
            .ifPresent(c -> alert(new FamilyRepository.Family(c.family(), c.familyName(), c.owner()), e.userId(), c.name(), e.submissionId(), e.risk(), e.category(), c.level().equals("FULL") ? e.text() : null, false));
    }

    private void alert(FamilyRepository.Family f, UUID userId, String name, UUID submissionId, String risk, String category, String message, boolean manual) {
        int n = families.addAlert(f.id(), userId, submissionId, risk, category, message, manual);
        if (n == 0) return;
        families.receivers(f.id(), userId)
            .forEach(to -> outbox.publish(Events.NOTIFY, new Events.Notify(to.id(), to.email(), to.language(), "family-alert", "FAMILY", Map.of("member", name, "family", f.name()), appUrl + "/family")));
    }
}
