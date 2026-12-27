package ma.fiq.account.repository;



import java.util.List;
import java.util.Optional;
import java.util.UUID;
import ma.fiq.account.model.Dto.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Organizations, who belongs to them, and what was done in them. */
@Repository
public class OrganizationRepository {
    private final JdbcClient jdbc;

    public OrganizationRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<OrgView> of(UUID userId) {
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

    public Optional<OrgRole> roleOf(UUID orgId, UUID userId) {
        return jdbc.sql("select role from org_member where org_id = ? and user_id = ?").params(orgId, userId).query(String.class).optional().map(OrgRole::valueOf);
    }

    public int countOwned(UUID userId) {
        return jdbc.sql("select count(*) from org_member where user_id = ? and role = 'OWNER'").param(userId).query(Integer.class).single();
    }

    public void create(UUID id, String name, Sector sector) {
        jdbc.sql("insert into organization(id, name, sector) values (?, ?, ?)").params(id, name, sector.name()).update();
    }

    public void addOwner(UUID orgId, UUID userId) {
        jdbc.sql("insert into org_member(org_id, user_id, role) values (?, ?, 'OWNER')").params(orgId, userId).update();
    }

    public void update(UUID orgId, String name, Sector sector) {
        jdbc.sql("update organization set name = ?, sector = ? where id = ?").params(name, sector.name(), orgId).update();
    }

    public List<Member> members(UUID orgId) {
        return jdbc.sql("select p.user_id, p.name, p.email, m.role, m.joined_at from org_member m join profile p using (user_id) where m.org_id = ? order by m.joined_at").param(orgId)
            .query((r, n) -> new Member(r.getObject(1, UUID.class), r.getString(2), r.getString(3), OrgRole.valueOf(r.getString(4)), r.getTimestamp(5).toInstant())).list();
    }

    public void changeRole(UUID orgId, UUID memberId, OrgRole role) {
        jdbc.sql("update org_member set role = ? where org_id = ? and user_id = ?").params(role.name(), orgId, memberId).update();
    }

    public void removeMember(UUID orgId, UUID memberId) {
        jdbc.sql("delete from org_member where org_id = ? and user_id = ?").params(orgId, memberId).update();
    }

    public Optional<UUID> lock(UUID orgId) {
        return jdbc.sql("select id from organization where id = ? for update").param(orgId).query(UUID.class).optional();
    }

    public boolean hasOtherOwner(UUID orgId, UUID leaving) {
        return jdbc.sql("select exists(select 1 from org_member where org_id = ? and role = 'OWNER' and user_id <> ?)").params(orgId, leaving).query(Boolean.class).single();
    }

    public int seatsTaken(UUID orgId) {
        return jdbc.sql("select (select count(*) from org_member where org_id = :o) + (select count(*) from invitation where kind = 'ORG' and target_id = :o and status = 'PENDING' and expires_at > now())")
            .param("o", orgId).query(Integer.class).single();
    }

    public String nameOf(UUID orgId) {
        return jdbc.sql("select name from organization where id = ?").param(orgId).query(String.class).single();
    }

    public List<AuditView> audit(UUID orgId) {
        return jdbc.sql("select e.action, p.name, e.detail, e.at from audit_event e left join profile p on p.user_id = e.actor where e.org_id = ? order by e.at desc limit 50").param(orgId)
            .query((r, n) -> new AuditView(r.getString(1), r.getString(2), r.getString(3), r.getTimestamp(4).toInstant())).list();
    }

    public void addAudit(UUID orgId, UUID actor, String action, String detail) {
        jdbc.sql("insert into audit_event(org_id, actor, action, detail) values (?, ?, ?, ?)").params(orgId, actor, action, detail).update();
    }

    public void addMember(UUID orgId, UUID userId, String role) {
        jdbc.sql("insert into org_member(org_id, user_id, role) values (?, ?, ?) on conflict do nothing").params(orgId, userId, role).update();
    }

    public List<AdminOrg> all() {
        return jdbc.sql("""
            select o.id, o.name, o.sector, coalesce(s.plan, 'SANDBOX'), (select count(*) from org_member m where m.org_id = o.id), o.demo
            from organization o left join subscription s on s.owner_type = 'ORG' and s.owner_id = o.id and s.status <> 'ENDED' order by o.created_at desc limit 200""")
            .query((r, n) -> new AdminOrg(r.getObject(1, UUID.class), r.getString(2), r.getString(3), r.getString(4), r.getInt(5), r.getBoolean(6))).list();
    }

    public int deleteDemo(UUID id) {
        return jdbc.sql("delete from organization where id = ? and demo").param(id).update();
    }
}
