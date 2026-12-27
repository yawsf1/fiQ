package ma.fiq.account.repository;



import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import ma.fiq.account.model.Dto.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class PaymentRepository {
    private final JdbcClient jdbc;

    public PaymentRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public record Owned(OwnerType type, UUID owner, PaymentView payment) {}

    private static PaymentView paymentRow(ResultSet r, int n) throws SQLException {
        Timestamp settled = r.getTimestamp("settled_at");
        return new PaymentView(r.getObject("id", UUID.class), PlanCode.valueOf(r.getString("plan")), r.getString("reason"), r.getInt("amount_mad"), r.getString("status"), r.getString("method"),
            r.getString("failure_code"), r.getString("invoice_number"), r.getTimestamp("created_at").toInstant(), settled == null ? null : settled.toInstant());
    }

    public List<PaymentView> recent(OwnerType type, UUID owner) {
        return jdbc.sql("select * from payment where owner_type = ? and owner_id = ? order by created_at desc limit 50").params(type.name(), owner).query(PaymentRepository::paymentRow).list();
    }

    public void create(UUID createdBy, CheckoutRequest r, OwnerType type, UUID owner, String reason, int amount) {
        jdbc.sql("insert into payment(id, idempotency_key, owner_type, owner_id, created_by, plan, reason, amount_mad, status) values (?, ?, ?, ?, ?, ?, ?, ?, 'PENDING') on conflict (created_by, idempotency_key) do nothing")
            .params(UUID.randomUUID(), r.idempotencyKey(), type.name(), owner, createdBy, r.plan().name(), reason, amount).update();
    }

    public PaymentView byKey(UUID createdBy, String idempotencyKey) {
        return jdbc.sql("select * from payment where created_by = ? and idempotency_key = ?").params(createdBy, idempotencyKey).query(PaymentRepository::paymentRow).single();
    }

    public Optional<Owned> find(UUID paymentId, boolean lock) {
        return jdbc.sql("select * from payment where id = ?" + (lock ? " for update" : "")).param(paymentId)
            .query((r, n) -> new Owned(OwnerType.valueOf(r.getString("owner_type")), r.getObject("owner_id", UUID.class), paymentRow(r, n))).optional();
    }

    public void process(UUID paymentId, DemoMethod method) {
        jdbc.sql("update payment set status = 'PROCESSING', method = ? where id = ?").params(method.name(), paymentId).update();
    }

    public int cancel(UUID paymentId) {
        return jdbc.sql("update payment set status = 'CANCELLED', settled_at = now() where id = ? and status = 'PENDING'").param(paymentId).update();
    }

    public void fail(UUID paymentId) {
        jdbc.sql("update payment set status = 'FAILED', failure_code = method, settled_at = now() where id = ?").param(paymentId).update();
    }

    public long nextInvoice() {
        return jdbc.sql("select nextval('invoice_seq')").query(Long.class).single();
    }

    public void succeed(UUID paymentId, String invoice) {
        jdbc.sql("update payment set status = 'SUCCEEDED', settled_at = now(), invoice_number = ? where id = ?").params(invoice, paymentId).update();
    }

    public Optional<UUID> lastPayer(OwnerType type, UUID owner) {
        return jdbc.sql("select created_by from payment where owner_type = ? and owner_id = ? order by created_at desc limit 1").params(type.name(), owner).query(UUID.class).optional();
    }

    public void createRenewal(UUID id, String idempotencyKey, OwnerType type, UUID owner, UUID payer, Plan next) {
        jdbc.sql("insert into payment(id, idempotency_key, owner_type, owner_id, created_by, plan, reason, amount_mad, status, method) values (?, ?, ?, ?, ?, ?, 'RENEWAL', ?, 'PROCESSING', 'APPROVED') on conflict do nothing")
            .params(id, idempotencyKey, type.name(), owner, payer, next.code().name(), next.priceMad()).update();
    }

    public UUID latestPaid(OwnerType type, UUID owner) {
        return jdbc.sql("select id from payment where owner_type = ? and owner_id = ? and status = 'SUCCEEDED' order by settled_at desc limit 1").params(type.name(), owner).query(UUID.class).single();
    }

    public void refund(UUID paymentId) {
        jdbc.sql("update payment set status = 'REFUNDED' where id = ?").param(paymentId).update();
    }
}
