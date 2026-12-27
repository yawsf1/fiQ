package ma.fiq.account.service;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.Year;
import java.util.List;
import java.util.UUID;
import ma.fiq.account.model.Dto.*;
import ma.fiq.account.repository.PaymentRepository;
import ma.fiq.account.repository.PlanRepository;
import ma.fiq.account.repository.SubscriptionRepository;
import ma.fiq.common.error.ApiException;
import ma.fiq.common.error.ErrorCode;
import ma.fiq.common.events.Events;
import ma.fiq.common.events.Outbox;
import ma.fiq.common.security.Actor;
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
    private final PlanRepository plans;
    private final SubscriptionRepository subscriptions;
    private final PaymentRepository payments;
    private final Outbox outbox;

    public BillingService(PlanRepository plans, SubscriptionRepository subscriptions, PaymentRepository payments, Outbox outbox) {
        this.plans = plans;
        this.subscriptions = subscriptions;
        this.payments = payments;
        this.outbox = outbox;
    }

    public List<Plan> plans() {
        return plans.all();
    }

    public Plan plan(PlanCode code) {
        return plans.get(code);
    }

    private static PlanCode free(OwnerType type) {
        return type == OwnerType.USER ? PlanCode.FREE : PlanCode.SANDBOX;
    }

    private SubscriptionView live(OwnerType type, UUID owner, boolean lock) {
        return subscriptions.live(type, owner, lock).orElse(null);
    }

    public Entitlements entitlements(OwnerType type, UUID owner) {
        SubscriptionView s = live(type, owner, false);
        Plan p = plan(s == null ? free(type) : s.plan());
        return new Entitlements(p.code().name(), p.dailyChecks(), p.familySeats(), p.orgSeats(), p.monthlyCalls());
    }

    public Billing billing(OwnerType type, UUID owner) {
        SubscriptionView s = live(type, owner, false);
        List<PaymentView> recent = payments.recent(type, owner);
        return new Billing(plan(s == null ? free(type) : s.plan()), s, recent);
    }

    /** Creates (or returns, for a repeated idempotency key) a PENDING payment. Downgrades are scheduled and cost nothing now. */
    @Transactional
    public PaymentView checkout(Actor a, OwnerType type, UUID owner, CheckoutRequest r) {
        Plan target = plan(r.plan());
        if (target.audience() != type || target.priceMad() == 0) throw new ApiException(ErrorCode.INVALID_STATE);
        SubscriptionView s = live(type, owner, true);
        if (s != null && s.plan() == r.plan() && s.status().equals("ACTIVE")) throw new ApiException(ErrorCode.INVALID_STATE);
        String reason = s != null && s.plan() != r.plan() ? "UPGRADE" : "SUBSCRIBE";
        payments.create(a.id(), r, type, owner, reason, target.priceMad());
        PaymentView p = payments.byKey(a.id(), r.idempotencyKey());
        if (p.plan() != r.plan()) throw new ApiException(ErrorCode.CONFLICT); // key reused for a different purchase
        return p;
    }

    public PaymentRepository.Owned find(UUID paymentId, boolean lock) {
        return payments.find(paymentId, lock).orElseThrow(ApiException::notFound);
    }

    @Transactional
    public PaymentView confirm(UUID paymentId, DemoMethod method) {
        PaymentRepository.Owned p = find(paymentId, true);
        if (p.payment().status().equals("PENDING")) {
            payments.process(paymentId, method);
            outbox.publish(Events.PAYMENT_PROCESSING, new Events.PaymentProcessing(paymentId));
        } // confirming twice is harmless: the first confirmation wins
        return find(paymentId, false).payment();
    }

    @Transactional
    public PaymentView cancelPayment(UUID paymentId) {
        if (payments.cancel(paymentId) == 0) throw new ApiException(ErrorCode.INVALID_STATE);
        return find(paymentId, false).payment();
    }

    /** The simulator's decision, applied once: payment, invoice, subscription and entitlements in one transaction. */
    @Transactional
    public void settle(UUID paymentId) {
        PaymentRepository.Owned p = find(paymentId, true);
        if (!p.payment().status().equals("PROCESSING")) return;
        if (!DemoMethod.APPROVED.name().equals(p.payment().method())) {
            payments.fail(paymentId);
            return;
        }
        long number = payments.nextInvoice();
        payments.succeed(paymentId, "DEMO-" + Year.now() + "-" + number);
        activate(p.type(), p.owner(), p.payment().plan());
    }

    private void activate(OwnerType type, UUID owner, PlanCode plan) {
        Timestamp end = Timestamp.from(Instant.now().plus(PERIOD));
        SubscriptionView s = live(type, owner, true);
        if (s == null) {
            subscriptions.create(type, owner, plan, end);
        } else {
            subscriptions.renew(s.id(), plan, end);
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
        subscriptions.cancel(s.id());
    }

    @Transactional
    public void resume(OwnerType type, UUID owner) {
        SubscriptionView s = live(type, owner, true);
        if (s == null || !s.status().equals("CANCELLING")) throw new ApiException(ErrorCode.INVALID_STATE);
        subscriptions.resume(s.id());
    }

    @Transactional
    public void downgrade(OwnerType type, UUID owner, PlanCode to) {
        SubscriptionView s = live(type, owner, true);
        Plan target = plan(to);
        if (s == null || target.audience() != type || target.priceMad() == 0 || target.priceMad() >= plan(s.plan()).priceMad()) throw new ApiException(ErrorCode.INVALID_STATE);
        subscriptions.scheduleChange(s.id(), to);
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
            subscriptions.end(s.id());
            changed(type, owner, free(type));
            return;
        }
        Plan next = plan(s.nextPlan() == null ? s.plan() : s.nextPlan());
        UUID payer = payments.lastPayer(type, owner).orElse(owner);
        UUID id = UUID.randomUUID();
        payments.createRenewal(id, "renewal:" + s.id() + ":" + s.currentPeriodEnd().toEpochMilli(), type, owner, payer, next);
        outbox.publish(Events.PAYMENT_PROCESSING, new Events.PaymentProcessing(id));
    }

    @Scheduled(cron = "0 15 3 * * *")
    @Transactional
    public void renewDue() {
        subscriptions.due()
            .forEach(d -> renew(d.type(), d.owner(), live(d.type(), d.owner(), true)));
    }

    @Transactional
    public PaymentView refund(UUID paymentId) {
        PaymentRepository.Owned p = find(paymentId, true);
        if (!p.payment().status().equals("SUCCEEDED") || p.payment().settledAt().isBefore(Instant.now().minus(REFUND_WINDOW))) throw new ApiException(ErrorCode.INVALID_STATE);
        UUID latest = payments.latestPaid(p.type(), p.owner());
        if (!latest.equals(paymentId)) throw new ApiException(ErrorCode.INVALID_STATE);
        payments.refund(paymentId);
        SubscriptionView s = live(p.type(), p.owner(), true);
        if (s != null) {
            subscriptions.end(s.id());
            changed(p.type(), p.owner(), free(p.type()));
        }
        return find(paymentId, false).payment();
    }

}
