package ma.fiq.account.repository;



import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import ma.fiq.account.model.Dto.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class InvitationRepository {
    private final JdbcClient jdbc;

    public InvitationRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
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

    public record Answered(String kind, UUID target, String role) {}

    public int countFor(String email) {
        return jdbc.sql("select count(*) from invitation where email = ? and status = 'PENDING' and expires_at > now()").param(email).query(Integer.class).single();
    }

    public boolean alreadyMember(String kind, UUID targetId, String email) {
        return jdbc.sql("select exists(select 1 from " + (kind.equals("ORG") ? "org_member m where m.org_id" : "family_member m where m.family_id") + " = ? and m.user_id = (select user_id from profile where email = ?))").params(targetId, email).query(Boolean.class).single();
    }

    public void revokePrevious(String kind, UUID targetId, String email) {
        jdbc.sql("update invitation set status = 'REVOKED' where kind = ? and target_id = ? and email = ? and status = 'PENDING'").params(kind, targetId, email).update();
    }

    public void create(String kind, UUID targetId, String email, String role, String tokenHash, UUID invitedBy, Instant expiresAt) {
        jdbc.sql("insert into invitation(id, kind, target_id, email, role, token_hash, invited_by, expires_at) values (?, ?, ?, ?, ?, ?, ?, ?)")
            .params(UUID.randomUUID(), kind, targetId, email, role, tokenHash, invitedBy, Timestamp.from(expiresAt)).update();
    }

    public List<Invitation> pendingFor(String email) {
        return jdbc.sql(INVITATION + "i.email = ? order by i.created_at desc").param(email).query(InvitationRepository::invitationRow).list();
    }

    public List<Invitation> pendingOf(String kind, UUID targetId) {
        return jdbc.sql(INVITATION + "i.kind = ? and i.target_id = ? order by i.created_at desc").params(kind, targetId).query(InvitationRepository::invitationRow).list();
    }

    public int revokeForOrganization(UUID invitationId, UUID orgId) {
        return jdbc.sql("update invitation set status = 'REVOKED' where id = ? and kind = 'ORG' and target_id = ? and status = 'PENDING'").params(invitationId, orgId).update();
    }

    public Optional<Answered> answer(UUID invitationId, String email, boolean accept) {
        return jdbc.sql("update invitation set status = ? where id = ? and email = ? and status = 'PENDING' and expires_at > now() returning kind, target_id, role")
            .params(accept ? "ACCEPTED" : "DECLINED", invitationId, email)
            .query((r, n) -> new Answered(r.getString(1), r.getObject(2, UUID.class), r.getString(3))).optional();
    }

    public int revokeForFamily(UUID invitationId, UUID familyId) {
        return jdbc.sql("update invitation set status = 'REVOKED' where id = ? and kind = 'FAMILY' and target_id = ? and status = 'PENDING'").params(invitationId, familyId).update();
    }

    public void revokeAllOfFamily(UUID familyId) {
        jdbc.sql("update invitation set status = 'REVOKED' where kind = 'FAMILY' and target_id = ? and status = 'PENDING'").param(familyId).update();
    }
}
