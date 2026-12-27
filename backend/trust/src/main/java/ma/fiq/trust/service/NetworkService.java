package ma.fiq.trust.service;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import ma.fiq.common.cache.JsonCache;
import ma.fiq.common.error.ApiException;
import ma.fiq.common.error.ErrorCode;
import ma.fiq.common.events.Events;
import ma.fiq.common.events.Outbox;
import ma.fiq.common.security.Actor;
import ma.fiq.common.security.Hashes;
import ma.fiq.common.web.PageResult;
import ma.fiq.trust.model.Dto.*;
import ma.fiq.trust.model.Pattern;
import ma.fiq.trust.repository.CheckRepository;
import ma.fiq.trust.repository.PaymentAlertRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * What no single bank can see: the same new account being paid by strangers in several banks at once. The pattern only
 * ever asks the payer to confirm. Together with a report it becomes high risk, and banks that already paid are told.
 */
@Service
public class NetworkService {
    private final CheckRepository checks;
    private final PaymentAlertRepository alerts;
    private final JsonCache cache;
    private final Outbox outbox;
    private final String pepper;

    public NetworkService(CheckRepository checks, PaymentAlertRepository alerts, JsonCache cache, Outbox outbox, @Value("${fiq.pepper}") String pepper) {
        this.checks = checks;
        this.alerts = alerts;
        this.cache = cache;
        this.outbox = outbox;
        this.pepper = pepper;
    }

    /** The bank's own reference is scrambled per bank, so the same customer cannot be followed between banks. */
    public String payer(UUID orgId, String reference) {
        return reference == null || reference.isBlank() ? null : Hashes.hmac(orgId + ":" + reference.strip(), pepper);
    }

    /** Strangers who paid this account recently, not counting {@code self}: paying twice is not a pattern. */
    public Pattern pattern(String beneficiary, UUID org, String payer) {
        String self = payer == null ? org == null ? "" : org.toString() : payer;
        return checks.pattern(beneficiary, self);
    }

    /** Tells every bank whose customers paid this account, once, and again only if the verdict gets worse. */
    @Transactional
    public void alert(String beneficiary, String subject, Verdict verdict) {
        if (verdict != Verdict.HIGH_RISK && verdict != Verdict.CONFIRMED_CAMPAIGN) return;
        var exposed = checks.exposed(beneficiary);
        for (CheckRepository.Exposed x : exposed) {
            int changed = alerts.raise(x.org(), beneficiary, subject, verdict, x.payments(), x.amount(), x.last());
            if (changed > 0) outbox.publish(Events.PAYMENTS_AT_RISK, new Events.PaymentsAtRisk(x.org(), subject, x.payments(), x.amount()));
        }
    }

    public PageResult<AlertView> alerts(UUID orgId, boolean open, int page) {
        long total = alerts.count(orgId, open);
        var items = alerts.page(orgId, open, page);
        return new PageResult<>(items, total, page, 20);
    }

    public AlertView handle(UUID orgId, UUID id, Outcome outcome) {
        return alerts.handle(orgId, id, outcome, Actor.current().name()).orElseThrow(() -> alerts.exists(orgId, id) ? new ApiException(ErrorCode.INVALID_STATE) : ApiException.notFound());
    }

    private record Months(List<MonthCount> months) {}

    /** Totals are near-live so a payment shows up while people watch; the long history changes slowly. */
    public Network stats() {
        return cache.get("public:network", Duration.ofSeconds(3), Network.class, () -> {
            var months = cache.get("months", Duration.ofMinutes(15), Months.class, () -> new Months(checks.months())).months;
            int raised = alerts.countAll();
            return checks.network(raised, months);
        });
    }
}
