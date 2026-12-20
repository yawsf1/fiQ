package ma.fiq.trust;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDate;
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
import ma.fiq.trust.Dto.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * What no single bank can see: the same new account being paid by strangers in several banks at once. The pattern only
 * ever asks the payer to confirm. Together with a report it becomes high risk, and banks that already paid are told.
 */
@Service
public class NetworkService {
    static final int PAYERS = 3;
    static final int BANKS = 3;
    private static final String WINDOW = "interval '2 hours'";
    /** An account the network has known for longer than this is an established shop or person, not a fresh mule. */
    private static final String NEW_FOR = "interval '48 hours'";
    private static final String EXPOSURE = "interval '30 days'";

    record Pattern(int payers, int banks, boolean fresh) {
        static final Pattern NONE = new Pattern(0, 0, false);

        boolean unusual() {
            return fresh && payers >= PAYERS && banks >= BANKS;
        }
    }

    private final JdbcClient jdbc;
    private final JsonCache cache;
    private final Outbox outbox;
    private final String pepper;

    NetworkService(JdbcClient jdbc, JsonCache cache, Outbox outbox, @Value("${fiq.pepper}") String pepper) {
        this.jdbc = jdbc;
        this.cache = cache;
        this.outbox = outbox;
        this.pepper = pepper;
    }

    /** The bank's own reference is scrambled per bank, so the same customer cannot be followed between banks. */
    String payer(UUID orgId, String reference) {
        return reference == null || reference.isBlank() ? null : Hashes.hmac(orgId + ":" + reference.strip(), pepper);
    }

    /** Strangers who paid this account recently, not counting {@code self}: paying twice is not a pattern. */
    Pattern pattern(String beneficiary, UUID org, String payer) {
        String self = payer == null ? org == null ? "" : org.toString() : payer;
        return jdbc.sql("""
            select count(distinct coalesce(payer, org_id::text)) filter (where recent and coalesce(payer, org_id::text) <> :self), count(distinct org_id) filter (where recent and coalesce(payer, org_id::text) <> :self), coalesce(min(at) > now() - %s, false)
            from (select payer, org_id, at, at > now() - %s as recent from trust_check where beneficiary = :b and counts) t""".formatted(NEW_FOR, WINDOW))
            .param("self", self).param("b", beneficiary).query((r, n) -> new Pattern(r.getInt(1), r.getInt(2), r.getBoolean(3))).single();
    }

    /** Tells every bank whose customers paid this account, once, and again only if the verdict gets worse. */
    @Transactional
    public void alert(String beneficiary, String subject, Verdict verdict) {
        if (verdict != Verdict.HIGH_RISK && verdict != Verdict.CONFIRMED_CAMPAIGN) return;
        record Exposed(UUID org, int payments, long amount, Timestamp last) {}
        var exposed = jdbc.sql("select org_id, count(*), sum(amount_mad), max(at) from trust_check where beneficiary = ? and kind = 'TRANSACTION' and decision <> 'HOLD' and at > now() - " + EXPOSURE + " group by org_id").param(beneficiary)
            .query((r, n) -> new Exposed(r.getObject(1, UUID.class), r.getInt(2), r.getLong(3), r.getTimestamp(4))).list();
        for (Exposed x : exposed) {
            int changed = jdbc.sql("""
                insert into payment_alert(id, org_id, beneficiary, subject, verdict, payments, amount_mad, last_paid) values (?, ?, ?, ?, ?, ?, ?, ?)
                on conflict (org_id, beneficiary) do update set verdict = excluded.verdict, payments = excluded.payments, amount_mad = excluded.amount_mad, last_paid = excluded.last_paid,
                    outcome = null, handled_by = null, handled_at = null, created_at = now()
                where payment_alert.payments < excluded.payments or (payment_alert.verdict = 'HIGH_RISK' and excluded.verdict = 'CONFIRMED_CAMPAIGN')""")
                .params(UUID.randomUUID(), x.org, beneficiary, subject, verdict.name(), x.payments, x.amount, x.last).update();
            if (changed > 0) outbox.publish(Events.PAYMENTS_AT_RISK, new Events.PaymentsAtRisk(x.org, subject, x.payments, x.amount));
        }
    }

    private static AlertView view(ResultSet r, int n) throws SQLException {
        Timestamp handled = r.getTimestamp("handled_at");
        String outcome = r.getString("outcome");
        return new AlertView(r.getObject("id", UUID.class), r.getString("subject"), Verdict.valueOf(r.getString("verdict")), r.getInt("payments"), r.getLong("amount_mad"), r.getTimestamp("last_paid").toInstant(),
            outcome == null ? null : Outcome.valueOf(outcome), r.getString("handled_by"), handled == null ? null : handled.toInstant(), r.getBoolean("demo"), r.getTimestamp("created_at").toInstant());
    }

    PageResult<AlertView> alerts(UUID orgId, boolean open, int page) {
        String where = " from payment_alert where org_id = :o and (not :open or handled_at is null)";
        long total = jdbc.sql("select count(*)" + where).param("o", orgId).param("open", open).query(Long.class).single();
        var items = jdbc.sql("select *" + where + " order by handled_at is not null, created_at desc limit 20 offset :p").param("o", orgId).param("open", open).param("p", page * 20L).query(NetworkService::view).list();
        return new PageResult<>(items, total, page, 20);
    }

    AlertView handle(UUID orgId, UUID id, Outcome outcome) {
        return jdbc.sql("update payment_alert set outcome = ?, handled_by = ?, handled_at = now() where id = ? and org_id = ? and handled_at is null returning *").params(outcome.name(), Actor.current().name(), id, orgId)
            .query(NetworkService::view).optional().orElseThrow(() -> jdbc.sql("select exists(select 1 from payment_alert where id = ? and org_id = ?)").params(id, orgId).query(Boolean.class).single() ? new ApiException(ErrorCode.INVALID_STATE) : ApiException.notFound());
    }

    private record Months(List<MonthCount> months) {}

    /** Totals are near-live so a payment shows up while people watch; the long history changes slowly. */
    Network stats() {
        return cache.get("public:network", Duration.ofSeconds(3), Network.class, () -> {
            var months = cache.get("months", Duration.ofMinutes(15), Months.class, () -> new Months(jdbc.sql("""
                select date_trunc('month', at)::date, count(*), count(*) filter (where decision <> 'ALLOW') from trust_check where counts and kind = 'TRANSACTION' and at > date_trunc('month', now()) - interval '35 months' group by 1 order by 1""")
                .query((r, n) -> new MonthCount(r.getObject(1, LocalDate.class), r.getInt(2), r.getInt(3))).list())).months;
            int alerts = jdbc.sql("select count(*) from payment_alert").query(Integer.class).single();
            return jdbc.sql("""
                select count(distinct org_id), count(*), count(*) filter (where decision = 'WARN'), count(*) filter (where decision = 'HOLD'), coalesce(sum(amount_mad) filter (where decision = 'HOLD'), 0), count(*) filter (where demo)
                from trust_check where counts and kind = 'TRANSACTION'""")
                .query((r, n) -> new Network(r.getInt(1), r.getLong(2), r.getLong(3), r.getLong(4), r.getLong(5), alerts, r.getLong(2) - r.getLong(6), months)).single();
        });
    }
}
