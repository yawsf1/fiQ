package ma.fiq.account;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import ma.fiq.account.Dto.*;
import ma.fiq.common.client.ServiceClient;
import ma.fiq.common.error.ApiException;
import ma.fiq.common.error.ErrorCode;
import ma.fiq.common.events.Events;
import ma.fiq.common.events.Outbox;
import ma.fiq.common.security.Actor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.HttpClientErrorException;

/**
 * Family Guardian. The protected person is always in control: sharing is off until they turn it on, they can see
 * exactly what was shared, and nobody else can change their setting.
 */
@Service
public class FamilyService {
    private final JdbcClient jdbc;
    private final AccountService accounts;
    private final BillingService billing;
    private final Outbox outbox;
    private final ServiceClient submissions;
    private final String appUrl;

    FamilyService(JdbcClient jdbc, AccountService accounts, BillingService billing, Outbox outbox, ServiceClient submissionClient, @Value("${fiq.app-url}") String appUrl) {
        this.jdbc = jdbc;
        this.accounts = accounts;
        this.billing = billing;
        this.outbox = outbox;
        this.submissions = submissionClient;
        this.appUrl = appUrl;
    }

    private record Family(UUID id, String name, UUID ownerId) {}

    private Family mine(UUID userId) {
        return jdbc.sql("select f.id, f.name, f.owner_id from family f join family_member m on m.family_id = f.id where m.user_id = ?").param(userId)
            .query((r, n) -> new Family(r.getObject(1, UUID.class), r.getString(2), r.getObject(3, UUID.class))).optional().orElseThrow(ApiException::notFound);
    }

    private Family owned(UUID userId) {
        Family f = mine(userId);
        if (!f.ownerId.equals(userId)) throw new ApiException(ErrorCode.ACCESS_DENIED);
        return f;
    }

    @Transactional
    public FamilyView create(Actor a, FamilyRequest r) {
        accounts.profile(a);
        if (jdbc.sql("select exists(select 1 from family_member where user_id = ?)").param(a.id()).query(Boolean.class).single()) throw new ApiException(ErrorCode.ALREADY_MEMBER);
        UUID id = UUID.randomUUID();
        jdbc.sql("insert into family(id, name, owner_id) values (?, ?, ?)").params(id, r.name().strip(), a.id()).update();
        jdbc.sql("insert into family_member(family_id, user_id) values (?, ?)").params(id, a.id()).update();
        return view(a);
    }

    public FamilyView view(Actor a) {
        Family f = mine(a.id());
        List<FamilyMember> members = jdbc.sql("select p.user_id, p.name, m.share_level, m.receive_alerts from family_member m join profile p using (user_id) where m.family_id = ? order by m.joined_at").param(f.id)
            .query((r, n) -> new FamilyMember(r.getObject(1, UUID.class), r.getString(2), r.getObject(1, UUID.class).equals(f.ownerId), ShareLevel.valueOf(r.getString(3)), r.getBoolean(4))).list();
        List<FamilyAlert> alerts = jdbc.sql("select a.id, p.name, p.user_id, a.risk, a.category, a.message, a.manual, a.created_at from family_alert a join profile p using (user_id) where a.family_id = ? order by a.created_at desc limit 30").param(f.id)
            .query((r, n) -> new FamilyAlert(r.getObject(1, UUID.class), r.getString(2), r.getObject(3, UUID.class), r.getString(4), r.getString(5), r.getString(6), r.getBoolean(7), r.getTimestamp(8).toInstant())).list();
        return new FamilyView(f.id, f.name, f.ownerId, billing.entitlements(OwnerType.USER, f.ownerId).familySeats(), members, accounts.pendingOf("FAMILY", f.id), alerts);
    }

    @Transactional
    public void invite(Actor a, FamilyInviteRequest r) {
        Family f = owned(a.id());
        jdbc.sql("select id from family where id = ? for update").param(f.id).query(UUID.class).single();
        int used = jdbc.sql("select (select count(*) from family_member where family_id = :f) + (select count(*) from invitation where kind = 'FAMILY' and target_id = :f and status = 'PENDING' and expires_at > now())")
            .param("f", f.id).query(Integer.class).single();
        int seats = billing.entitlements(OwnerType.USER, f.ownerId).familySeats();
        if (used >= seats) throw new ApiException(ErrorCode.PLAN_LIMIT, Map.of("limit", seats));
        accounts.invite(a, "FAMILY", f.id, f.name, r.email(), null);
    }

    @Transactional
    public void revokeInvitation(Actor a, UUID id) {
        Family f = owned(a.id());
        if (jdbc.sql("update invitation set status = 'REVOKED' where id = ? and kind = 'FAMILY' and target_id = ? and status = 'PENDING'").params(id, f.id).update() == 0) throw ApiException.notFound();
    }

    /** Consent belongs to the member: there is no parameter for changing someone else's. */
    @Transactional
    public void consent(Actor a, ConsentRequest r) {
        Family f = mine(a.id());
        jdbc.sql("update family_member set consent_at = case when share_level = ? then consent_at else now() end, share_level = ?, receive_alerts = ? where user_id = ?")
            .params(r.shareLevel().name(), r.shareLevel().name(), r.receiveAlerts(), a.id()).update();
        if (r.shareLevel() != ShareLevel.FULL) {
            jdbc.sql("update family_alert set message = null where family_id = ? and user_id = ? and not manual").params(f.id, a.id()).update();
        }
    }

    @Transactional
    public void remove(Actor a, UUID memberId) {
        Family f = mine(a.id());
        boolean leaving = a.id().equals(memberId);
        if (!leaving && !f.ownerId.equals(a.id())) throw new ApiException(ErrorCode.ACCESS_DENIED);
        if (memberId.equals(f.ownerId)) {
            jdbc.sql("update invitation set status = 'REVOKED' where kind = 'FAMILY' and target_id = ? and status = 'PENDING'").param(f.id).update();
            jdbc.sql("delete from family where id = ?").param(f.id).update();
            return;
        }
        if (jdbc.sql("delete from family_member where family_id = ? and user_id = ?").params(f.id, memberId).update() == 0) throw ApiException.notFound();
        jdbc.sql("delete from family_alert where family_id = ? and user_id = ?").params(f.id, memberId).update();
    }

    private record SharedSubmission(UUID userId, String risk, String category, String content) {}

    /** Manual share of one result. Ownership is checked against the submission service, not the request. */
    @Transactional
    public void share(Actor a, ShareRequest r) {
        Family f = mine(a.id());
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
        record Consent(UUID family, String familyName, UUID owner, String level, String name) {}
        jdbc.sql("select f.id, f.name, f.owner_id, m.share_level, p.name from family_member m join family f on f.id = m.family_id join profile p on p.user_id = m.user_id where m.user_id = ? and m.share_level <> 'NONE' and m.consent_at <= ?").params(e.userId(), java.sql.Timestamp.from(e.submittedAt() == null ? e.at().minusSeconds(60) : e.submittedAt()))
            .query((r, n) -> new Consent(r.getObject(1, UUID.class), r.getString(2), r.getObject(3, UUID.class), r.getString(4), r.getString(5))).optional()
            .ifPresent(c -> alert(new Family(c.family, c.familyName, c.owner), e.userId(), c.name, e.submissionId(), e.risk(), e.category(), c.level.equals("FULL") ? e.text() : null, false));
    }

    private void alert(Family f, UUID userId, String name, UUID submissionId, String risk, String category, String message, boolean manual) {
        int n = jdbc.sql("""
            insert into family_alert(id, family_id, user_id, submission_id, risk, category, message, manual) values (?, ?, ?, ?, ?, ?, ?, ?)
            on conflict (family_id, submission_id) do update set message = coalesce(excluded.message, family_alert.message), manual = true
            where excluded.manual and not family_alert.manual""")
            .params(UUID.randomUUID(), f.id, userId, submissionId, risk, category, message, manual).update();
        if (n == 0) return;
        record Receiver(UUID id, String email, String language) {}
        jdbc.sql("select p.user_id, case when p.email_alerts then p.email end, p.language from family_member m join profile p using (user_id) where m.family_id = ? and m.receive_alerts and m.user_id <> ?")
            .params(f.id, userId).query((r, i) -> new Receiver(r.getObject(1, UUID.class), r.getString(2), r.getString(3))).list()
            .forEach(to -> outbox.publish(Events.NOTIFY, new Events.Notify(to.id, to.email, to.language, "family-alert", "FAMILY", Map.of("member", name, "family", f.name), appUrl + "/family")));
    }
}
