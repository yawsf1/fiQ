package ma.fiq.trust;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import ma.fiq.common.error.ApiException;
import ma.fiq.common.error.ErrorCode;
import ma.fiq.common.security.Actor;
import ma.fiq.common.security.Hashes;
import ma.fiq.trust.Dto.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Keys look like {@code fiq_<8 public chars>_<secret>}. Only a peppered HMAC of the whole key is stored. */
@Service
class KeyService {
    record Client(UUID keyId, UUID orgId, Set<Scope> scopes) {}

    private final JdbcClient jdbc;
    private final String pepper;

    KeyService(JdbcClient jdbc, @Value("${fiq.pepper}") String pepper) {
        this.jdbc = jdbc;
        this.pepper = pepper;
    }

    private static Instant at(ResultSet r, String c) throws SQLException {
        Timestamp t = r.getTimestamp(c);
        return t == null ? null : t.toInstant();
    }

    private static KeyView view(ResultSet r, int n) throws SQLException {
        return new KeyView(r.getObject("id", UUID.class), r.getString("name"), r.getString("prefix"), Arrays.stream((String[]) r.getArray("scopes").getArray()).map(Scope::valueOf).toList(),
            r.getBoolean("simulator"), at(r, "created_at"), at(r, "expires_at"), at(r, "revoked_at"), at(r, "last_used_at"), r.getBoolean("demo"));
    }

    List<KeyView> list(UUID orgId) {
        return jdbc.sql("select * from api_key where org_id = ? and not simulator order by revoked_at nulls first, created_at desc").param(orgId).query(KeyService::view).list();
    }

    @Transactional
    public NewKey create(UUID orgId, String name, Set<Scope> scopes, Duration ttl, boolean simulator) {
        if (!simulator && jdbc.sql("select count(*) from api_key where org_id = ? and revoked_at is null and not simulator").param(orgId).query(Integer.class).single() >= 10) throw new ApiException(ErrorCode.PLAN_LIMIT);
        String prefix = "fiq_" + Hashes.sha256(Hashes.randomToken()).substring(0, 8);
        String secret = prefix + "_" + Hashes.randomToken();
        UUID id = UUID.randomUUID();
        jdbc.sql("insert into api_key(id, org_id, name, prefix, secret_hash, scopes, simulator, created_by, expires_at) values (?, ?, ?, ?, ?, ?, ?, ?, ?)")
            .params(id, orgId, name.strip(), prefix, Hashes.hmac(secret, pepper), scopes.stream().map(Enum::name).toArray(String[]::new), simulator, Actor.current().id(), ttl == null ? null : Timestamp.from(Instant.now().plus(ttl))).update();
        audit(orgId, simulator ? "SIMULATOR_KEY" : "KEY_CREATED", name);
        return new NewKey(get(orgId, id), secret);
    }

    private KeyView get(UUID orgId, UUID id) {
        return jdbc.sql("select * from api_key where id = ? and org_id = ?").params(id, orgId).query(KeyService::view).optional().orElseThrow(ApiException::notFound);
    }

    @Transactional
    public void revoke(UUID orgId, UUID id) {
        KeyView k = get(orgId, id);
        if (jdbc.sql("update api_key set revoked_at = now() where id = ? and revoked_at is null").param(id).update() == 0) throw new ApiException(ErrorCode.INVALID_STATE);
        audit(orgId, "KEY_REVOKED", k.name());
    }

    /** The old key keeps working for 24 hours so a deployment can switch over. */
    @Transactional
    public NewKey rotate(UUID orgId, UUID id) {
        KeyView old = get(orgId, id);
        if (old.revokedAt() != null) throw new ApiException(ErrorCode.INVALID_STATE);
        NewKey fresh = create(orgId, old.name(), Set.copyOf(old.scopes()), old.expiresAt() == null ? null : Duration.between(old.createdAt(), old.expiresAt()), false);
        jdbc.sql("update api_key set expires_at = least(coalesce(expires_at, 'infinity'), now() + interval '24 hours') where id = ?").param(id).update();
        audit(orgId, "KEY_ROTATED", old.name());
        return fresh;
    }

    Client authenticate(String raw) {
        if (raw == null || raw.length() > 100 || !raw.matches("fiq_[0-9a-f]{8}_[A-Za-z0-9_-]{43}")) throw new ApiException(ErrorCode.INVALID_API_KEY);
        record Row(UUID id, UUID org, String hash, String[] scopes) {}
        Row k = jdbc.sql("select id, org_id, secret_hash, scopes from api_key where prefix = ? and revoked_at is null and (expires_at is null or expires_at > now())").param(raw.substring(0, 12))
            .query((r, n) -> new Row(r.getObject(1, UUID.class), r.getObject(2, UUID.class), r.getString(3), (String[]) r.getArray(4).getArray())).optional().orElse(null);
        boolean ok = MessageDigest.isEqual(Hashes.hmac(raw, pepper).getBytes(StandardCharsets.UTF_8), (k == null ? "" : k.hash).getBytes(StandardCharsets.UTF_8));
        if (k == null || !ok) throw new ApiException(ErrorCode.INVALID_API_KEY);
        jdbc.sql("update api_key set last_used_at = now() where id = ? and (last_used_at is null or last_used_at < now() - interval '1 minute')").param(k.id).update();
        return new Client(k.id, k.org, Arrays.stream(k.scopes).map(Scope::valueOf).collect(java.util.stream.Collectors.toSet()));
    }

    void audit(UUID orgId, String action, String detail) {
        jdbc.sql("insert into key_audit(org_id, actor, action, detail) values (?, ?, ?, ?)").params(orgId, Actor.current().name(), action, detail).update();
    }

    List<AuditItem> auditOf(UUID orgId) {
        return jdbc.sql("select action, actor, detail, at from key_audit where org_id = ? order by at desc limit 50").param(orgId).query((r, n) -> new AuditItem(r.getString(1), r.getString(2), r.getString(3), r.getTimestamp(4).toInstant())).list();
    }
}
