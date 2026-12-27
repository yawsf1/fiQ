package ma.fiq.trust.repository;



import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import ma.fiq.trust.model.Dto.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Calls used per month. */
@Repository
public class UsageRepository {
    private final JdbcClient jdbc;

    public UsageRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public int consume(UUID orgId, LocalDate month, int quota) {
        return jdbc.sql("insert into monthly_usage(org_id, month, used) select ?, ?, 1 where ? > 0 on conflict (org_id, month) do update set used = monthly_usage.used + 1 where monthly_usage.used < ?").params(orgId, month, quota, quota).update();
    }

    public Optional<Integer> used(UUID orgId, LocalDate month) {
        return jdbc.sql("select used from monthly_usage where org_id = ? and month = ?").params(orgId, month).query(Integer.class).optional();
    }
}
