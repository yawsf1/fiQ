package ma.fiq.identity.repository;



import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Sign-ins through Google or another provider. */
@Repository
public class LinkedAccountRepository {
    private final JdbcClient jdbc;

    public LinkedAccountRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<UUID> find(String provider, String subject) {
        return jdbc.sql("select user_id from oauth_identity where provider = ? and subject = ?").params(provider, subject).query(UUID.class).optional();
    }

    public void link(String provider, String subject, UUID userId) {
        jdbc.sql("insert into oauth_identity(provider, subject, user_id) values (?, ?, ?)").params(provider, subject, userId).update();
    }
}
