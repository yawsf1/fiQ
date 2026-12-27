package ma.fiq.intelligence.repository;



import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import ma.fiq.intelligence.model.Dto.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class DisputeRepository {
    private final JdbcClient jdbc;

    public DisputeRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public record Pending(UUID id, UUID indicator, String reason, boolean demo, Instant at) {}

    public record Resolved(UUID indicator, UUID user) {}

    public void open(UUID indicatorId, UUID userId, String reason) {
        jdbc.sql("insert into dispute(id, indicator_id, user_id, reason) values (?, ?, ?, ?) on conflict (indicator_id, user_id) where status = 'OPEN' do update set reason = excluded.reason").params(UUID.randomUUID(), indicatorId, userId, reason).update();
    }

    public void withdraw(UUID indicatorId, UUID userId) {
        jdbc.sql("update dispute set status = 'REJECTED', resolved_at = now() where indicator_id = ? and user_id = ? and status = 'OPEN'").params(indicatorId, userId).update();
    }

    public List<Pending> pending() {
        return jdbc.sql("select id, indicator_id, reason, demo, created_at from dispute where status = 'OPEN' order by created_at limit 50")
            .query((r, n) -> new Pending(r.getObject(1, UUID.class), r.getObject(2, UUID.class), r.getString(3), r.getBoolean(4), r.getTimestamp(5).toInstant())).list();
    }

    public Optional<Resolved> resolve(UUID disputeId, boolean accept) {
        return jdbc.sql("update dispute set status = ?, resolved_at = now() where id = ? and status = 'OPEN' returning indicator_id, user_id").params(accept ? "ACCEPTED" : "REJECTED", disputeId)
            .query((r, n) -> new Resolved(r.getObject(1, UUID.class), r.getObject(2, UUID.class))).optional();
    }

    public void createDemo(UUID id, UUID indicatorId, UUID userId, String reason) {
        jdbc.sql("insert into dispute(id, indicator_id, user_id, reason, demo) values (?, ?, ?, ?, true)").params(id, indicatorId, userId, reason).update();
    }
}
