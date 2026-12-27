package ma.fiq.identity.repository;



import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Single-use links sent by email. Only a fingerprint of each token is kept. */
@Repository
public class TokenRepository {
    private final JdbcClient jdbc;

    public TokenRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void discard(UUID userId, String purpose) {
        jdbc.sql("delete from one_time_token where user_id = ? and purpose = ?").params(userId, purpose).update();
    }

    public void create(String hash, UUID userId, String purpose, Instant expiresAt) {
        jdbc.sql("insert into one_time_token(hash, user_id, purpose, expires_at) values (?, ?, ?, ?)")
            .params(hash, userId, purpose, java.sql.Timestamp.from(expiresAt)).update();
    }

    public Optional<UUID> use(String hash, String purpose) {
        return jdbc.sql("update one_time_token set used_at = now() where hash = ? and purpose = ? and used_at is null and expires_at > now() returning user_id")
            .params(hash, purpose).query(UUID.class).optional();
    }
}
