package ma.fiq.account;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import ma.fiq.account.Dto.*;
import ma.fiq.common.Region;
import ma.fiq.common.error.ApiException;
import ma.fiq.common.error.ErrorCode;
import ma.fiq.common.events.Events;
import ma.fiq.common.events.Outbox;
import ma.fiq.common.security.Actor;
import ma.fiq.common.security.Hashes;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Profiles, organizations and invitations. */
@Service
public class AccountService {
    private final JdbcClient jdbc;
    private final Outbox outbox;
    private final BillingService billing;
    private final String appUrl;

    AccountService(JdbcClient jdbc, Outbox outbox, BillingService billing, @Value("${fiq.app-url}") String appUrl) {
        this.jdbc = jdbc;
        this.outbox = outbox;
        this.billing = billing;
        this.appUrl = appUrl;
    }

    // ---- profile ----------------------------------------------------------------------------------------------------

    static Profile profileRow(ResultSet r, int n) throws SQLException {
        String region = r.getString("region");
        return new Profile(r.getObject("user_id", UUID.class), r.getString("email"), r.getString("name"), r.getString("language"), r.getString("theme"),
            region == null ? null : Region.valueOf(region), r.getBoolean("contribute"), r.getBoolean("email_alerts"), r.getBoolean("campaign_alerts"));
    }

    @Transactional
    public void createProfile(UUID id, String email, String name, String language) {
        jdbc.sql("insert into profile(user_id, email, name, language) values (?, ?, ?, ?) on conflict (user_id) do nothing").params(id, email, name, language).update();
    }

    /** The profile normally arrives by event; creating it on first read closes the gap if the user is faster than the broker. */
    @Transactional
    public Profile profile(Actor a) {
        return jdbc.sql("select * from profile where user_id = ?").param(a.id()).query(AccountService::profileRow).optional().orElseGet(() -> {
            createProfile(a.id(), a.email(), a.name(), "fr");
            return jdbc.sql("select * from profile where user_id = ?").param(a.id()).query(AccountService::profileRow).single();
        });
    }

    @Transactional
    public Profile updateProfile(Actor a, ProfileRequest r) {
        profile(a);
        jdbc.sql("update profile set name = ?, language = ?, theme = ?, region = ?, contribute = ?, email_alerts = ?, campaign_alerts = ? where user_id = ?")
            .params(r.name().strip(), r.language(), r.theme(), r.region() == null ? null : r.region().name(), r.contribute(), r.emailAlerts(), r.campaignAlerts(), a.id()).update();
        return profile(a);
    }

    @Transactional
    public Overview overview(Actor a) {
        Profile p = profile(a);
        UUID family = jdbc.sql("select family_id from family_member where user_id = ?").param(a.id()).query(UUID.class).optional().orElse(null);
        int pending = jdbc.sql("select count(*) from invitation where email = ? and status = 'PENDING' and expires_at > now()").param(a.email()).query(Integer.class).single();
        return new Overview(p, organizations(a.id()), billing.entitlements(OwnerType.USER, a.id()), family, pending);
    }

    // ---- organizations ----------------------------------------------------------------------------------------------

    public List<OrgView> organizations(UUID userId) {
        return jdbc.sql("""
            select o.*, m.role, coalesce(s.plan, 'SANDBOX') as plan, p.org_seats,
                   (select count(*) from org_member x where x.org_id = o.id) as members
            from org_member m join organization o on o.id = m.org_id
            left join subscription s on s.owner_type = 'ORG' and s.owner_id = o.id and s.status <> 'ENDED'
            join plan p on p.code = coalesce(s.plan, 'SANDBOX')
            where m.user_id = ? order by o.created_at""").param(userId)
            .query((r, n) -> new OrgView(r.getObject("id", UUID.class), r.getString("name"), Sector.valueOf(r.getString("sector")), OrgRole.valueOf(r.getString("role")),
                r.getString("plan"), r.getInt("members"), r.getInt("org_seats"), r.getBoolean("demo"))).list();
    }

    public OrgRole roleOf(UUID orgId, UUID userId) {
        return jdbc.sql("select role from org_member where org_id = ? and user_id = ?").params(orgId, userId).query(String.class).optional().map(OrgRole::valueOf).orElse(null);
    }

    /** Non-members get 404, so organization ids cannot be probed. */
    public OrgRole require(UUID orgId, UUID userId, Set<OrgRole> allowed) {
        OrgRole role = roleOf(orgId, userId);
        if (role == null) throw ApiException.notFound();
        if (!allowed.contains(role)) throw new ApiException(ErrorCode.ACCESS_DENIED);
        return role;
    }

    static final Set<OrgRole> ANY = Set.of(OrgRole.values());
    static final Set<OrgRole> MANAGERS = Set.of(OrgRole.OWNER, OrgRole.ADMIN);

    @Transactional
    public OrgView createOrganization(Actor a, OrgRequest r) {
        profile(a);
        int owned = jdbc.sql("select count(*) from org_member where user_id = ? and role = 'OWNER'").param(a.id()).query(Integer.class).single();
        if (owned >= 5) throw new ApiException(ErrorCode.PLAN_LIMIT);
        UUID id = UUID.randomUUID();
        jdbc.sql("insert into organization(id, name, sector) values (?, ?, ?)").params(id, r.name().strip(), r.sector().name()).update();
        jdbc.sql("insert into org_member(org_id, user_id, role) values (?, ?, 'OWNER')").params(id, a.id()).update();
        audit(id, a.id(), "ORG_CREATED", r.name());
        return organizations(a.id()).stream().filter(o -> o.id().equals(id)).findFirst().orElseThrow();
    }

    @Transactional
    public void updateOrganization(Actor a, UUID orgId, OrgRequest r) {
        require(orgId, a.id(), MANAGERS);
        jdbc.sql("update organization set name = ?, sector = ? where id = ?").params(r.name().strip(), r.sector().name(), orgId).update();
        audit(orgId, a.id(), "ORG_UPDATED", r.name());
    }

    public List<Member> members(Actor a, UUID orgId) {
        require(orgId, a.id(), ANY);
        return jdbc.sql("select p.user_id, p.name, p.email, m.role, m.joined_at from org_member m join profile p using (user_id) where m.org_id = ? order by m.joined_at").param(orgId)
            .query((r, n) -> new Member(r.getObject(1, UUID.class), r.getString(2), r.getString(3), OrgRole.valueOf(r.getString(4)), r.getTimestamp(5).toInstant())).list();
    }

    @Transactional
    public void changeRole(Actor a, UUID orgId, UUID memberId, OrgRole role) {
        OrgRole mine = requireOver(a, orgId, memberId);
        if (role == OrgRole.OWNER && mine != OrgRole.OWNER) throw new ApiException(ErrorCode.ACCESS_DENIED);
        if (role != OrgRole.OWNER) keepAnOwner(orgId, memberId);
        jdbc.sql("update org_member set role = ? where org_id = ? and user_id = ?").params(role.name(), orgId, memberId).update();
        audit(orgId, a.id(), "ROLE_CHANGED", nameOf(memberId) + " → " + role);
    }

    @Transactional
    public void removeMember(Actor a, UUID orgId, UUID memberId) {
        lock(orgId); // two owners leaving at once must not both succeed
        if (a.id().equals(memberId)) require(orgId, a.id(), ANY);
        else requireOver(a, orgId, memberId);
        keepAnOwner(orgId, memberId);
        jdbc.sql("delete from org_member where org_id = ? and user_id = ?").params(orgId, memberId).update();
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
        jdbc.sql("select id from organization where id = ? for update").param(orgId).query(UUID.class).optional().orElseThrow(ApiException::notFound);
    }

    private String nameOf(UUID userId) {
        return jdbc.sql("select name from profile where user_id = ?").param(userId).query(String.class).optional().orElse("?");
    }

    private void keepAnOwner(UUID orgId, UUID leaving) {
        boolean another = jdbc.sql("select exists(select 1 from org_member where org_id = ? and role = 'OWNER' and user_id <> ?)").params(orgId, leaving).query(Boolean.class).single();
        if (!another) throw new ApiException(ErrorCode.LAST_OWNER);
    }

    @Transactional
    public void inviteToOrganization(Actor a, UUID orgId, OrgInviteRequest r) {
        OrgRole mine = require(orgId, a.id(), MANAGERS);
        if (r.role() == OrgRole.OWNER && mine != OrgRole.OWNER) throw new ApiException(ErrorCode.ACCESS_DENIED);
        jdbc.sql("select id from organization where id = ? for update").param(orgId).query(UUID.class).single();
        int used = jdbc.sql("select (select count(*) from org_member where org_id = :o) + (select count(*) from invitation where kind = 'ORG' and target_id = :o and status = 'PENDING' and expires_at > now())")
            .param("o", orgId).query(Integer.class).single();
        int seats = billing.entitlements(OwnerType.ORG, orgId).orgSeats();
        if (used >= seats) throw new ApiException(ErrorCode.PLAN_LIMIT, Map.of("limit", seats));
        String name = jdbc.sql("select name from organization where id = ?").param(orgId).query(String.class).single();
        invite(a, "ORG", orgId, name, r.email(), r.role().name());
        audit(orgId, a.id(), "MEMBER_INVITED", r.role().name());
    }

    public List<AuditView> audit(Actor a, UUID orgId) {
        require(orgId, a.id(), MANAGERS);
        return jdbc.sql("select e.action, p.name, e.detail, e.at from audit_event e left join profile p on p.user_id = e.actor where e.org_id = ? order by e.at desc limit 50").param(orgId)
            .query((r, n) -> new AuditView(r.getString(1), r.getString(2), r.getString(3), r.getTimestamp(4).toInstant())).list();
    }

    void audit(UUID orgId, UUID actor, String action, String detail) {
        jdbc.sql("insert into audit_event(org_id, actor, action, detail) values (?, ?, ?, ?)").params(orgId, actor, action, detail).update();
    }

    // ---- invitations (organizations and families) -------------------------------------------------------------------

    void invite(Actor a, String kind, UUID targetId, String targetName, String rawEmail, String role) {
        String email = rawEmail.strip().toLowerCase(Locale.ROOT);
        String table = kind.equals("ORG") ? "org_member m where m.org_id" : "family_member m where m.family_id";
        boolean member = jdbc.sql("select exists(select 1 from " + table + " = ? and m.user_id = (select user_id from profile where email = ?))").params(targetId, email).query(Boolean.class).single();
        if (member) throw new ApiException(ErrorCode.ALREADY_MEMBER);
        jdbc.sql("update invitation set status = 'REVOKED' where kind = ? and target_id = ? and email = ? and status = 'PENDING'").params(kind, targetId, email).update();
        String token = Hashes.randomToken();
        jdbc.sql("insert into invitation(id, kind, target_id, email, role, token_hash, invited_by, expires_at) values (?, ?, ?, ?, ?, ?, ?, ?)")
            .params(UUID.randomUUID(), kind, targetId, email, role, Hashes.sha256(token), a.id(), Timestamp.from(Instant.now().plus(Duration.ofDays(7)))).update();
        record Target(UUID userId, String language) {}
        Target existing = jdbc.sql("select user_id, language from profile where email = ?").param(email)
            .query((r, n) -> new Target(r.getObject(1, UUID.class), r.getString(2))).optional().orElse(new Target(null, profile(a).language()));
        outbox.publish(Events.NOTIFY, new Events.Notify(existing.userId, email, existing.language, kind.equals("ORG") ? "org-invitation" : "family-invitation", "INVITATION",
            Map.of("inviter", a.name(), "target", targetName), appUrl + "/invitations?token=" + token));
    }

    private static final String INVITATION = """
        select i.id, i.kind, coalesce(o.name, f.name) as target, i.email, i.role, p.name as inviter, i.expires_at
        from invitation i join profile p on p.user_id = i.invited_by
        left join organization o on i.kind = 'ORG' and o.id = i.target_id
        left join family f on i.kind = 'FAMILY' and f.id = i.target_id
        where i.status = 'PENDING' and i.expires_at > now() and\s""";

    private static Invitation invitationRow(ResultSet r, int n) throws SQLException {
        return new Invitation(r.getObject(1, UUID.class), r.getString(2), r.getString(3), r.getString(4), r.getString(5), r.getString(6), r.getTimestamp(7).toInstant());
    }

    public List<Invitation> pendingFor(Actor a) {
        return jdbc.sql(INVITATION + "i.email = ? order by i.created_at desc").param(a.email()).query(AccountService::invitationRow).list();
    }

    List<Invitation> pendingOf(String kind, UUID targetId) {
        return jdbc.sql(INVITATION + "i.kind = ? and i.target_id = ? order by i.created_at desc").params(kind, targetId).query(AccountService::invitationRow).list();
    }

    public List<Invitation> orgInvitations(Actor a, UUID orgId) {
        require(orgId, a.id(), MANAGERS);
        return pendingOf("ORG", orgId);
    }

    @Transactional
    public void revokeOrgInvitation(Actor a, UUID orgId, UUID invitationId) {
        require(orgId, a.id(), MANAGERS);
        int n = jdbc.sql("update invitation set status = 'REVOKED' where id = ? and kind = 'ORG' and target_id = ? and status = 'PENDING'").params(invitationId, orgId).update();
        if (n == 0) throw ApiException.notFound();
        audit(orgId, a.id(), "INVITATION_REVOKED", null);
    }

    /** Only the mailbox that was invited can answer, whoever holds the link. */
    @Transactional
    public void answer(Actor a, UUID invitationId, boolean accept) {
        record Row(String kind, UUID target, String role) {}
        profile(a);
        Row i = jdbc.sql("update invitation set status = ? where id = ? and email = ? and status = 'PENDING' and expires_at > now() returning kind, target_id, role")
            .params(accept ? "ACCEPTED" : "DECLINED", invitationId, a.email())
            .query((r, n) -> new Row(r.getString(1), r.getObject(2, UUID.class), r.getString(3))).optional().orElseThrow(() -> new ApiException(ErrorCode.INVALID_TOKEN));
        if (!accept) return;
        if (i.kind.equals("ORG")) {
            jdbc.sql("insert into org_member(org_id, user_id, role) values (?, ?, ?) on conflict do nothing").params(i.target, a.id(), i.role).update();
            audit(i.target, a.id(), "MEMBER_JOINED", i.role);
        } else {
            boolean elsewhere = jdbc.sql("select exists(select 1 from family_member where user_id = ?)").param(a.id()).query(Boolean.class).single();
            if (elsewhere) throw new ApiException(ErrorCode.ALREADY_MEMBER);
            jdbc.sql("insert into family_member(family_id, user_id) values (?, ?)").params(i.target, a.id()).update();
        }
    }
}
