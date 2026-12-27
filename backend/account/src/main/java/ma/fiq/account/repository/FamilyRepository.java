package ma.fiq.account.repository;



import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import ma.fiq.account.model.Dto.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class FamilyRepository {
    private final JdbcClient jdbc;

    public FamilyRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public record Family(UUID id, String name, UUID ownerId) {}

    /** What a member had agreed to share at a given moment. */
    public record Consent(UUID family, String familyName, UUID owner, String level, String name) {}

    public Optional<UUID> familyOf(UUID userId) {
        return jdbc.sql("select family_id from family_member where user_id = ?").param(userId).query(UUID.class).optional();
    }

    public boolean hasFamily(UUID userId) {
        return jdbc.sql("select exists(select 1 from family_member where user_id = ?)").param(userId).query(Boolean.class).single();
    }

    public void addMember(UUID familyId, UUID userId) {
        jdbc.sql("insert into family_member(family_id, user_id) values (?, ?)").params(familyId, userId).update();
    }

    public Optional<Family> of(UUID userId) {
        return jdbc.sql("select f.id, f.name, f.owner_id from family f join family_member m on m.family_id = f.id where m.user_id = ?").param(userId)
            .query((r, n) -> new Family(r.getObject(1, UUID.class), r.getString(2), r.getObject(3, UUID.class))).optional();
    }

    public void create(UUID id, String name, UUID ownerId) {
        jdbc.sql("insert into family(id, name, owner_id) values (?, ?, ?)").params(id, name, ownerId).update();
    }

    public List<FamilyMember> members(UUID familyId, UUID ownerId) {
        return jdbc.sql("select p.user_id, p.name, m.share_level, m.receive_alerts from family_member m join profile p using (user_id) where m.family_id = ? order by m.joined_at").param(familyId)
            .query((r, n) -> new FamilyMember(r.getObject(1, UUID.class), r.getString(2), r.getObject(1, UUID.class).equals(ownerId), ShareLevel.valueOf(r.getString(3)), r.getBoolean(4))).list();
    }

    public List<FamilyAlert> alerts(UUID familyId) {
        return jdbc.sql("select a.id, p.name, p.user_id, a.risk, a.category, a.message, a.manual, a.created_at from family_alert a join profile p using (user_id) where a.family_id = ? order by a.created_at desc limit 30").param(familyId)
            .query((r, n) -> new FamilyAlert(r.getObject(1, UUID.class), r.getString(2), r.getObject(3, UUID.class), r.getString(4), r.getString(5), r.getString(6), r.getBoolean(7), r.getTimestamp(8).toInstant())).list();
    }

    public void lock(UUID familyId) {
        jdbc.sql("select id from family where id = ? for update").param(familyId).query(UUID.class).single();
    }

    public int seatsTaken(UUID familyId) {
        return jdbc.sql("select (select count(*) from family_member where family_id = :f) + (select count(*) from invitation where kind = 'FAMILY' and target_id = :f and status = 'PENDING' and expires_at > now())")
            .param("f", familyId).query(Integer.class).single();
    }

    public void consent(UUID userId, ShareLevel level, boolean receiveAlerts) {
        jdbc.sql("update family_member set consent_at = case when share_level = ? then consent_at else now() end, share_level = ?, receive_alerts = ? where user_id = ?")
            .params(level.name(), level.name(), receiveAlerts, userId).update();
    }

    public void forgetMessages(UUID familyId, UUID userId) {
        jdbc.sql("update family_alert set message = null where family_id = ? and user_id = ? and not manual").params(familyId, userId).update();
    }

    public void delete(UUID familyId) {
        jdbc.sql("delete from family where id = ?").param(familyId).update();
    }

    public int removeMember(UUID familyId, UUID memberId) {
        return jdbc.sql("delete from family_member where family_id = ? and user_id = ?").params(familyId, memberId).update();
    }

    public void deleteAlerts(UUID familyId, UUID memberId) {
        jdbc.sql("delete from family_alert where family_id = ? and user_id = ?").params(familyId, memberId).update();
    }

    public Optional<Consent> consentAt(UUID userId, Instant at) {
        return jdbc.sql("select f.id, f.name, f.owner_id, m.share_level, p.name from family_member m join family f on f.id = m.family_id join profile p on p.user_id = m.user_id where m.user_id = ? and m.share_level <> 'NONE' and m.consent_at <= ?").params(userId, java.sql.Timestamp.from(at))
            .query((r, n) -> new Consent(r.getObject(1, UUID.class), r.getString(2), r.getObject(3, UUID.class), r.getString(4), r.getString(5))).optional();
    }

    public int addAlert(UUID familyId, UUID userId, UUID submissionId, String risk, String category, String message, boolean manual) {
        return jdbc.sql("""
            insert into family_alert(id, family_id, user_id, submission_id, risk, category, message, manual) values (?, ?, ?, ?, ?, ?, ?, ?)
            on conflict (family_id, submission_id) do update set message = coalesce(excluded.message, family_alert.message), manual = true
            where excluded.manual and not family_alert.manual""")
            .params(UUID.randomUUID(), familyId, userId, submissionId, risk, category, message, manual).update();
    }

    public List<Receiver> receivers(UUID familyId, UUID userId) {
        return jdbc.sql("select p.user_id, case when p.email_alerts then p.email end, p.language from family_member m join profile p using (user_id) where m.family_id = ? and m.receive_alerts and m.user_id <> ?")
            .params(familyId, userId).query((r, i) -> new Receiver(r.getObject(1, UUID.class), r.getString(2), r.getString(3))).list();
    }
}
