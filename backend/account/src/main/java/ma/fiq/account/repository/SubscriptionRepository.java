package ma.fiq.account.repository;



import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import ma.fiq.account.model.Dto.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class SubscriptionRepository {
    private final JdbcClient jdbc;

    public SubscriptionRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public record Due(OwnerType type, UUID owner) {}

    public Optional<SubscriptionView> live(OwnerType type, UUID owner, boolean lock) {
        return jdbc.sql("select id, plan, next_plan, status, current_period_end from subscription where owner_type = ? and owner_id = ? and status <> 'ENDED'" + (lock ? " for update" : ""))
            .params(type.name(), owner).query((r, n) -> new SubscriptionView(r.getObject(1, UUID.class), PlanCode.valueOf(r.getString(2)),
                r.getString(3) == null ? null : PlanCode.valueOf(r.getString(3)), r.getString(4), r.getTimestamp(5).toInstant())).optional();
    }

    public void create(OwnerType type, UUID owner, PlanCode plan, Timestamp end) {
        jdbc.sql("insert into subscription(id, owner_type, owner_id, plan, status, current_period_end) values (?, ?, ?, ?, 'ACTIVE', ?)").params(UUID.randomUUID(), type.name(), owner, plan.name(), end).update();
    }

    public void renew(UUID id, PlanCode plan, Timestamp end) {
        jdbc.sql("update subscription set plan = ?, next_plan = null, status = 'ACTIVE', current_period_end = ? where id = ?").params(plan.name(), end, id).update();
    }

    public void cancel(UUID id) {
        jdbc.sql("update subscription set status = 'CANCELLING', next_plan = null where id = ?").param(id).update();
    }

    public void resume(UUID id) {
        jdbc.sql("update subscription set status = 'ACTIVE' where id = ?").param(id).update();
    }

    public void scheduleChange(UUID id, PlanCode to) {
        jdbc.sql("update subscription set next_plan = ? where id = ?").params(to.name(), id).update();
    }

    public void end(UUID id) {
        jdbc.sql("update subscription set status = 'ENDED' where id = ?").param(id).update();
    }

    public List<Due> due() {
        return jdbc.sql("select owner_type, owner_id from subscription where status <> 'ENDED' and current_period_end < now() limit 500 for update skip locked")
            .query((r, n) -> new Due(OwnerType.valueOf(r.getString(1)), r.getObject(2, UUID.class))).list();
    }
}
