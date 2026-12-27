package ma.fiq.trust.repository;



import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import ma.fiq.trust.model.Dto.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class KeyRepository {
    private final JdbcClient jdbc;

    public KeyRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    private static Instant at(ResultSet r, String c) throws SQLException {
        Timestamp t = r.getTimestamp(c);
        return t == null ? null : t.toInstant();
    }

    private static KeyView view(ResultSet r, int n) throws SQLException {
        return new KeyView(r.getObject("id", UUID.class), r.getString("name"), r.getString("prefix"), Arrays.stream((String[]) r.getArray("scopes").getArray()).map(Scope::valueOf).toList(),
            r.getBoolean("simulator"), at(r, "created_at"), at(r, "expires_at"), at(r, "revoked_at"), at(r, "last_used_at"), r.getBoolean("demo"), List.of((String[]) r.getArray("allowed_addresses").getArray()));
    }

    public record Stored(UUID id, UUID org, String hash, String[] scopes, List<String> allowedAddresses) {}

    public List<KeyView> list(UUID orgId) {
        return jdbc.sql("select * from api_key where org_id = ? and not simulator order by revoked_at nulls first, created_at desc").param(orgId).query(KeyRepository::view).list();
    }

    public int countActive(UUID orgId) {
        return jdbc.sql("select count(*) from api_key where org_id = ? and revoked_at is null and not simulator").param(orgId).query(Integer.class).single();
    }

    public void create(UUID id, UUID orgId, String name, String prefix, String hash, Set<Scope> scopes, boolean simulator, UUID createdBy, Timestamp expiresAt, List<String> allowedAddresses) {
        jdbc.sql("insert into api_key(id, org_id, name, prefix, secret_hash, scopes, simulator, created_by, expires_at, allowed_addresses) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")
            .params(id, orgId, name, prefix, hash, scopes.stream().map(Enum::name).toArray(String[]::new), simulator, createdBy, expiresAt, allowedAddresses.toArray(String[]::new)).update();
    }

    public Optional<KeyView> find(UUID orgId, UUID id) {
        return jdbc.sql("select * from api_key where id = ? and org_id = ?").params(id, orgId).query(KeyRepository::view).optional();
    }

    public int revoke(UUID id) {
        return jdbc.sql("update api_key set revoked_at = now() where id = ? and revoked_at is null").param(id).update();
    }

    public void expireTomorrow(UUID id) {
        jdbc.sql("update api_key set expires_at = least(coalesce(expires_at, 'infinity'), now() + interval '24 hours') where id = ?").param(id).update();
    }

    public Optional<Stored> usable(String prefix) {
        return jdbc.sql("select id, org_id, secret_hash, scopes, allowed_addresses from api_key where prefix = ? and revoked_at is null and (expires_at is null or expires_at > now())").param(prefix)
            .query((r, n) -> new Stored(r.getObject(1, UUID.class), r.getObject(2, UUID.class), r.getString(3), (String[]) r.getArray(4).getArray(), List.of((String[]) r.getArray(5).getArray()))).optional();
    }

    public void touch(UUID id) {
        jdbc.sql("update api_key set last_used_at = now() where id = ? and (last_used_at is null or last_used_at < now() - interval '1 minute')").param(id).update();
    }

    public void addAudit(UUID orgId, String actor, String action, String detail) {
        jdbc.sql("insert into key_audit(org_id, actor, action, detail) values (?, ?, ?, ?)").params(orgId, actor, action, detail).update();
    }

    public List<AuditItem> audit(UUID orgId) {
        return jdbc.sql("select action, actor, detail, at from key_audit where org_id = ? order by at desc limit 50").param(orgId).query((r, n) -> new AuditItem(r.getString(1), r.getString(2), r.getString(3), r.getTimestamp(4).toInstant())).list();
    }
}
