package ma.fiq.account;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.Year;
import java.util.List;
import java.util.UUID;
import ma.fiq.account.Dto.*;
import ma.fiq.common.error.ApiException;
import ma.fiq.common.error.ErrorCode;
import ma.fiq.common.events.Events;
import ma.fiq.common.events.Outbox;
import ma.fiq.common.security.Actor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Subscriptions on top of a payment simulator. The simulator never sees card data: the customer picks a labelled
 * demo wallet. Settlement happens in a queue consumer, so PROCESSING is a real state and only the backend can
 * declare a payment successful.
 */
@Service
public class BillingService {
    private static final Duration PERIOD = Duration.ofDays(30);
    private static final Duration REFUND_WINDOW = Duration.ofDays(14);
    private final JdbcClient jdbc;
    private final Outbox outbox;

    BillingService(JdbcClient jdbc, Outbox outbox) {
        this.jdbc = jdbc;
        this.outbox = outbox;
    }

    private static Plan planRow(ResultSet r, int n) throws SQLException {
        return new Plan(PlanCode.valueOf(r.getString("code")), OwnerType.valueOf(r.getString("audience")), r.getInt("price_mad"), r.getBoolean("custom"),
            r.getInt("daily_checks"), r.getInt("family_seats"), r.getInt("org_seats"), r.getInt("monthly_calls"));
    }

    private static PaymentView paymentRow(ResultSet r, int n) throws SQLException {
        Timestamp settled = r.getTimestamp("settled_at");
        return new PaymentView(r.getObject("id", UUID.class), PlanCode.valueOf(r.getString("plan")), r.getString("reason"), r.getInt("amount_mad"), r.getString("status"), r.getString("method"),
            r.getString("failure_code"), r.getString("invoice_number"), r.getTimestamp("created_at").toInstant(), settled == null ? null : settled.toInstant());
    }

    public List<Plan> plans() {
        return jdbc.sql("select * from plan order by position").query(BillingService::planRow).list();
    }

    Plan plan(PlanCode code) {
        return jdbc.sql("select * from plan where code = ?").param(code.name()).query(BillingService::planRow).single();
    }

    private static PlanCode free(OwnerType type) {
        return type == OwnerType.USER ? PlanCode.FREE : PlanCode.SANDBOX;
    }

    private SubscriptionView live(OwnerType type, UUID owner, boolean lock) {
        return jdbc.sql("select id, plan, next_plan, status, current_period_end from subscription where owner_type = ? and owner_id = ? and status <> 'ENDED'" + (lock ? " for update" : ""))
            .params(type.name(), owner).query((r, n) -> new SubscriptionView(r.getObject(1, UUID.class), PlanCode.valueOf(r.getString(2)),
                r.getString(3) == null ? null : PlanCode.valueOf(r.getString(3)), r.getString(4), r.getTimestamp(5).toInstant())).optional().orElse(null);
    }

    public Entitlements entitlements(OwnerType type, UUID owner) {
        SubscriptionView s = live(type, owner, false);
        Plan p = plan(s == null ? free(type) : s.plan());
        return new Entitlements(p.code().name(), p.dailyChecks(), p.familySeats(), p.orgSeats(), p.monthlyCalls());
    }

    public Billing billing(OwnerType type, UUID owner) {
        SubscriptionView s = live(type, owner, false);
        List<PaymentView> payments = jdbc.sql("select * from payment where owner_type = ? and owner_id = ? order by created_at desc limit 50").params(type.name(), owner).query(BillingService::paymentRow).list();
        return new Billing(plan(s == null ? free(type) : s.plan()), s, payments);
    }

    /** Creates (or returns, for a repeated idempotency key) a PENDING payment. Downgrades are scheduled and cost nothing now. */
    @Transactional
    public PaymentView checkout(Actor a, OwnerType type, UUID owner, CheckoutRequest r) {
        Plan target = plan(r.plan());
        if (target.audience() != type || target.priceMad() == 0) throw new ApiException(ErrorCode.INVALID_STATE);
        SubscriptionView s = live(type, owner, true);
        if (s != null && s.plan() == r.plan() && s.status().equals("ACTIVE")) throw new ApiException(ErrorCode.INVALID_STATE);
        String reason = s != null && s.plan() != r.plan() ? "UPGRADE" : "SUBSCRIBE";
        jdbc.sql("insert into payment(id, idempotency_key, owner_type, owner_id, created_by, plan, reason, amount_mad, status) values (?, ?, ?, ?, ?, ?, ?, ?, 'PENDING') on conflict (created_by, idempotency_key) do nothing")
            .params(UUID.randomUUID(), r.idempotencyKey(), type.name(), owner, a.id(), r.plan().name(), reason, target.priceMad()).update();
        PaymentView p = jdbc.sql("select * from payment where created_by = ? and idempotency_key = ?").params(a.id(), r.idempotencyKey()).query(BillingService::paymentRow).single();
        if (p.plan() != r.plan()) throw new ApiException(ErrorCode.CONFLICT); // key reused for a different purchase
        return p;
    }

    record Owned(OwnerType type, UUID owner, PaymentView payment) {}

    Owned find(UUID paymentId, boolean lock) {
        return jdbc.sql("select * from payment where id = ?" + (lock ? " for update" : "")).param(paymentId)
            .query((r, n) -> new Owned(OwnerType.valueOf(r.getString("owner_type")), r.getObject("owner_id", UUID.class), paymentRow(r, n))).optional().orElseThrow(ApiException::notFound);
    }

    @Transactional
    public PaymentView confirm(UUID paymentId, DemoMethod method) {
        Owned p = find(paymentId, true);
        if (p.payment.status().equals("PENDING")) {
            jdbc.sql("update payment set status = 'PROCESSING', method = ? where id = ?").params(method.name(), paymentId).update();
            outbox.publish(Events.PAYMENT_PROCESSING, new Events.PaymentProcessing(paymentId));
        } // confirming twice is harmless: the first confirmation wins
        return find(paymentId, false).payment;
    }

    @Transactional
    public PaymentView cancelPayment(UUID paymentId) {
        if (jdbc.sql("update payment set status = 'CANCELLED', settled_at = now() where id = ? and status = 'PENDING'").param(paymentId).update() == 0) throw new ApiException(ErrorCode.INVALID_STATE);
        return find(paymentId, false).payment;
    }

    /** The simulator's decision, applied once: payment, invoice, subscription and entitlements in one transaction. */
    @Transactional
    public void settle(UUID paymentId) {
        Owned p = find(paymentId, true);
        if (!p.payment.status().equals("PROCESSING")) return;
        if (!DemoMethod.APPROVED.name().equals(p.payment.method())) {
            jdbc.sql("update payment set status = 'FAILED', failure_code = method, settled_at = now() where id = ?").param(paymentId).update();
            return;
        }
        long number = jdbc.sql("select nextval('invoice_seq')").query(Long.class).single();
        jdbc.sql("update payment set status = 'SUCCEEDED', settled_at = now(), invoice_number = ? where id = ?").params("DEMO-" + Year.now() + "-" + number, paymentId).update();
        activate(p.type, p.owner, p.payment.plan());
    }

    private void activate(OwnerType type, UUID owner, PlanCode plan) {
        Timestamp end = Timestamp.from(Instant.now().plus(PERIOD));
        SubscriptionView s = live(type, owner, true);
        if (s == null) {
            jdbc.sql("insert into subscription(id, owner_type, owner_id, plan, status, current_period_end) values (?, ?, ?, ?, 'ACTIVE', ?)").params(UUID.randomUUID(), type.name(), owner, plan.name(), end).update();
        } else {
            jdbc.sql("update subscription set plan = ?, next_plan = null, status = 'ACTIVE', current_period_end = ? where id = ?").params(plan.name(), end, s.id()).update();
        }
        changed(type, owner, plan);
    }

    private void changed(OwnerType type, UUID owner, PlanCode plan) {
        outbox.publish(Events.ENTITLEMENTS_CHANGED, new Events.EntitlementsChanged(type.name(), owner, plan.name()));
    }

    /** Keeps access until the period ends. */
    @Transactional
    public void cancel(OwnerType type, UUID owner) {
        SubscriptionView s = live(type, owner, true);
        if (s == null || !s.status().equals("ACTIVE")) throw new ApiException(ErrorCode.INVALID_STATE);
        jdbc.sql("update subscription set status = 'CANCELLING', next_plan = null where id = ?").param(s.id()).update();
    }

    @Transactional
    public void resume(OwnerType type, UUID owner) {
        SubscriptionView s = live(type, owner, true);
        if (s == null || !s.status().equals("CANCELLING")) throw new ApiException(ErrorCode.INVALID_STATE);
        jdbc.sql("update subscription set status = 'ACTIVE' where id = ?").param(s.id()).update();
    }

    @Transactional
    public void downgrade(OwnerType type, UUID owner, PlanCode to) {
        SubscriptionView s = live(type, owner, true);
        Plan target = plan(to);
        if (s == null || target.audience() != type || target.priceMad() == 0 || target.priceMad() >= plan(s.plan()).priceMad()) throw new ApiException(ErrorCode.INVALID_STATE);
        jdbc.sql("update subscription set next_plan = ? where id = ?").params(to.name(), s.id()).update();
    }

    /** Moves the clock to the end of the period, then runs the same code the nightly job runs. */
    @Transactional
    public void simulateRenewal(OwnerType type, UUID owner) {
        SubscriptionView s = live(type, owner, true);
        if (s == null) throw new ApiException(ErrorCode.INVALID_STATE);
        renew(type, owner, s);
    }

    private void renew(OwnerType type, UUID owner, SubscriptionView s) {
        if (s.status().equals("CANCELLING")) {
            jdbc.sql("update subscription set status = 'ENDED' where id = ?").param(s.id()).update();
            changed(type, owner, free(type));
            return;
        }
        Plan next = plan(s.nextPlan() == null ? s.plan() : s.nextPlan());
        UUID payer = jdbc.sql("select created_by from payment where owner_type = ? and owner_id = ? order by created_at desc limit 1").params(type.name(), owner).query(UUID.class).optional().orElse(owner);
        UUID id = UUID.randomUUID();
        jdbc.sql("insert into payment(id, idempotency_key, owner_type, owner_id, created_by, plan, reason, amount_mad, status, method) values (?, ?, ?, ?, ?, ?, 'RENEWAL', ?, 'PROCESSING', 'APPROVED') on conflict do nothing")
            .params(id, "renewal:" + s.id() + ":" + s.currentPeriodEnd().toEpochMilli(), type.name(), owner, payer, next.code().name(), next.priceMad()).update();
        outbox.publish(Events.PAYMENT_PROCESSING, new Events.PaymentProcessing(id));
    }

    @Scheduled(cron = "0 15 3 * * *")
    @Transactional
    public void renewDue() {
        record Due(OwnerType type, UUID owner) {}
        jdbc.sql("select owner_type, owner_id from subscription where status <> 'ENDED' and current_period_end < now() limit 500 for update skip locked")
            .query((r, n) -> new Due(OwnerType.valueOf(r.getString(1)), r.getObject(2, UUID.class))).list()
            .forEach(d -> renew(d.type, d.owner, live(d.type, d.owner, true)));
    }

    @Transactional
    public PaymentView refund(UUID paymentId) {
        Owned p = find(paymentId, true);
        if (!p.payment.status().equals("SUCCEEDED") || p.payment.settledAt().isBefore(Instant.now().minus(REFUND_WINDOW))) throw new ApiException(ErrorCode.INVALID_STATE);
        UUID latest = jdbc.sql("select id from payment where owner_type = ? and owner_id = ? and status = 'SUCCEEDED' order by settled_at desc limit 1").params(p.type.name(), p.owner).query(UUID.class).single();
        if (!latest.equals(paymentId)) throw new ApiException(ErrorCode.INVALID_STATE);
        jdbc.sql("update payment set status = 'REFUNDED' where id = ?").param(paymentId).update();
        SubscriptionView s = live(p.type, p.owner, true);
        if (s != null) {
            jdbc.sql("update subscription set status = 'ENDED' where id = ?").param(s.id()).update();
            changed(p.type, p.owner, free(p.type));
        }
        return find(paymentId, false).payment;
    }

}
