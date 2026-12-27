package ma.fiq.submission.repository;



import java.time.Instant;
import java.util.UUID;
import ma.fiq.submission.model.Dto.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** When each person checked something, for the daily limit. Never what. */
@Repository
public class CheckUsageRepository {
    private final JdbcClient jdbc;

    public CheckUsageRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public record Used(int n, Instant oldest) {}

    public Used last24Hours(UUID userId) {
        return jdbc.sql("select count(*), min(at) from check_usage where user_id = ? and at > now() - interval '24 hours'").param(userId)
            .query((r, n) -> new Used(r.getInt(1), r.getTimestamp(2) == null ? null : r.getTimestamp(2).toInstant())).single();
    }

    public void add(UUID submissionId, UUID userId) {
        jdbc.sql("insert into check_usage(submission_id, user_id) values (?, ?)").params(submissionId, userId).update();
    }

    public void forgetOld() {
        jdbc.sql("delete from check_usage where at < now() - interval '48 hours'").update();
    }
}
