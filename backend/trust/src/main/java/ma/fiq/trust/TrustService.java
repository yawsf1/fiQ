package ma.fiq.trust;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import ma.fiq.common.cache.JsonCache;
import ma.fiq.common.client.ServiceClient;
import ma.fiq.common.error.ApiException;
import ma.fiq.common.error.ErrorCode;
import ma.fiq.common.events.Events;
import ma.fiq.common.security.Hashes;
import ma.fiq.common.text.Indicators;
import ma.fiq.common.web.PageResult;
import ma.fiq.trust.Dto.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

@Service
class TrustService {
    record Ref(String type, String value, String display) {}
    record AssessRequest(String text, List<Ref> indicators) {}
    record Known(String display, double reputation, int independentReporters, String status) {}
    record Campaign(UUID id, String name, String status, int sharedIndicators) {}
    record Assessment(List<Known> indicators, Campaign campaign) {}

    private final JdbcClient jdbc;
    private final JsonCache cache;
    private final ServiceClient intelligence;
    private final Organizations organizations;
    private final MessageSource messages;
    private final NetworkService network;
    private final String pepper;

    TrustService(JdbcClient jdbc, JsonCache cache, ServiceClient intelligenceClient, Organizations organizations, MessageSource messages, NetworkService network, @Value("${fiq.pepper}") String pepper) {
        this.jdbc = jdbc;
        this.cache = cache;
        this.intelligence = intelligenceClient;
        this.organizations = organizations;
        this.messages = messages;
        this.network = network;
        this.pepper = pepper;
    }

    private Indicators.Indicator normalize(String field, Indicators.Type type, String value) {
        return Indicators.normalize(type, value, pepper).orElseThrow(() ->
            ApiException.field(field, "INVALID_" + type, "validation.invalid" + type.name().charAt(0) + type.name().substring(1).toLowerCase(), java.util.Map.of()));
    }

    /** Reputation is public knowledge, so this cache is shared between organizations; who asked is not part of it. */
    private Assessment assess(Indicators.Indicator i) {
        List<Ref> refs = new ArrayList<>(List.of(new Ref(i.type().name(), i.value(), i.display())));
        if (i.type() == Indicators.Type.URL) {
            Indicators.host(i.value()).flatMap(h -> Indicators.normalize(Indicators.Type.DOMAIN, h, pepper)).ifPresent(d -> refs.add(new Ref("DOMAIN", d.value(), d.display())));
        }
        return cache.get("public:" + i.type() + ":" + Hashes.sha256(i.value()), Duration.ofSeconds(60), Assessment.class,
            () -> intelligence.call(c -> c.post().uri("/internal/intelligence/assess").body(new AssessRequest("", refs)).retrieve().body(Assessment.class)));
    }

    private record Result(Verdict verdict, double score, List<Reason> reasons) {}

    private static Result verdict(List<Assessment> assessments, NetworkService.Pattern pattern) {
        double score = 0;
        Verdict verdict = Verdict.NO_KNOWN_RISK;
        List<Reason> reasons = new ArrayList<>();
        boolean reported = false;
        boolean cleared = false;
        for (Assessment a : assessments) {
            for (Known k : a.indicators()) {
                cleared |= k.status().equals("CLEARED");
                if (k.status().equals("CLEARED") || k.independentReporters() == 0) continue;
                reported = true;
                score = Math.max(score, k.reputation());
                Reason r = new Reason("REPORTED", k.independentReporters(), null, null, null);
                if (!reasons.contains(r)) reasons.add(r);
            }
            if (a.campaign() != null && a.campaign().sharedIndicators() > 0) {
                boolean verified = a.campaign().status().equals("VERIFIED");
                Reason r = new Reason(verified ? "VERIFIED_CAMPAIGN" : "POSSIBLE_CAMPAIGN", null, a.campaign().name(), null, null);
                if (!reasons.contains(r)) reasons.add(r);
                if (verified) {
                    verdict = Verdict.CONFIRMED_CAMPAIGN;
                    score = Math.max(score, 0.95);
                }
            }
        }
        if (pattern.unusual() && !cleared) {
            // Payments alone never accuse anyone; payments and a report are two independent signals.
            score = Math.max(score, reported ? 0.75 : 0.45);
            reasons.add(new Reason("UNUSUAL_PAYMENTS", null, null, pattern.payers(), pattern.banks()));
        }
        if (verdict != Verdict.CONFIRMED_CAMPAIGN) verdict = score >= 0.68 ? Verdict.HIGH_RISK : score >= 0.25 ? Verdict.CAUTION : Verdict.NO_KNOWN_RISK;
        if (reasons.isEmpty()) reasons.add(new Reason("NOTHING_REPORTED", null, null, null, null));
        return new Result(verdict, score, reasons);
    }

    /** One atomic statement, so parallel calls cannot slip past the quota. */
    private void consume(UUID orgId) {
        int quota = organizations.entitlements(orgId).monthlyCalls();
        LocalDate month = LocalDate.now().withDayOfMonth(1);
        int n = jdbc.sql("insert into monthly_usage(org_id, month, used) select ?, ?, 1 where ? > 0 on conflict (org_id, month) do update set used = monthly_usage.used + 1 where monthly_usage.used < ?").params(orgId, month, quota, quota).update();
        if (n == 0) throw new ApiException(ErrorCode.QUOTA_EXCEEDED, java.util.Map.of("limit", quota));
    }

    private record Payment(String beneficiary, String payer, Decision decision) {}

    private UUID record(KeyService.Client client, String kind, String subject, Result r, Integer amount, Payment payment, long start) {
        UUID id = UUID.randomUUID();
        jdbc.sql("insert into trust_check(id, org_id, key_id, kind, subject, verdict, score, amount_mad, latency_ms, beneficiary, payer, decision, counts) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")
            .params(id, client.orgId(), client.keyId(), kind, subject, r.verdict.name(), r.score, amount, (int) ((System.nanoTime() - start) / 1_000_000),
                payment == null ? null : payment.beneficiary, payment == null ? null : payment.payer, payment == null ? null : payment.decision.name(), !organizations.entitlements(client.orgId()).plan().equals("SANDBOX")).update();
        return id;
    }

    CheckResponse check(KeyService.Client client, CheckRequest q) {
        long start = System.nanoTime();
        var i = normalize("value", q.type(), q.value());
        consume(client.orgId());
        Result r = verdict(List.of(assess(i)), i.type() == Indicators.Type.RIB ? network.pattern(i.value(), null, null) : NetworkService.Pattern.NONE);
        UUID id = record(client, q.type().name(), i.display(), r, null, null, start);
        return new CheckResponse(id, q.type(), i.display(), r.verdict, r.score, r.reasons, Instant.now());
    }

    TransactionResponse assess(KeyService.Client client, TransactionRequest q) {
        long start = System.nanoTime();
        var rib = normalize("beneficiaryRib", Indicators.Type.RIB, q.beneficiaryRib());
        List<Assessment> all = new ArrayList<>();
        Indicators.Indicator phone = q.beneficiaryPhone() == null || q.beneficiaryPhone().isBlank() ? null : normalize("beneficiaryPhone", Indicators.Type.PHONE, q.beneficiaryPhone());
        consume(client.orgId());
        all.add(assess(rib));
        if (phone != null) all.add(assess(phone));
        String payer = network.payer(client.orgId(), q.payerRef());
        Result r = verdict(all, network.pattern(rib.value(), client.orgId(), payer));
        Decision d = switch (r.verdict) {
            case CONFIRMED_CAMPAIGN, HIGH_RISK -> Decision.HOLD;
            case CAUTION -> q.amountMad() >= 10_000 && r.reasons.stream().anyMatch(x -> x.code().equals("REPORTED")) ? Decision.HOLD : Decision.WARN;
            case NO_KNOWN_RISK -> Decision.ALLOW;
        };
        UUID id = record(client, "TRANSACTION", rib.display(), r, q.amountMad(), new Payment(rib.value(), payer, d), start);
        return new TransactionResponse(id, d, r.verdict, rib.display(), r.score, r.reasons, messages.getMessage(d == Decision.WARN && r.reasons.stream().noneMatch(x -> x.code().equals("REPORTED")) ? "trust.advice.PATTERN" : "trust.advice." + d, null, LocaleContextHolder.getLocale()), Instant.now());
    }

    /** An account gained or lost reputation: look again, and tell the banks whose customers already paid it. */
    void reconsider(Events.IndicatorChanged e) {
        if (!"RIB".equals(e.type())) return;
        var rib = new Indicators.Indicator(Indicators.Type.RIB, e.value(), e.display());
        network.alert(e.value(), e.display(), verdict(List.of(assess(rib)), network.pattern(e.value(), null, null)).verdict);
    }

    QuotaView quota(UUID orgId) {
        int used = jdbc.sql("select used from monthly_usage where org_id = ? and month = ?").params(orgId, LocalDate.now().withDayOfMonth(1)).query(Integer.class).optional().orElse(0);
        return new QuotaView(used, organizations.entitlements(orgId).monthlyCalls());
    }

    Usage usage(UUID orgId) {
        QuotaView q = quota(orgId);
        var days = jdbc.sql("""
            select g.day::date, count(t.id), count(t.id) filter (where t.verdict <> 'NO_KNOWN_RISK') from generate_series(current_date - 29, current_date, interval '1 day') g(day)
            left join trust_check t on t.org_id = ? and t.at >= g.day and t.at < g.day + interval '1 day' group by 1 order by 1""").param(orgId).query((r, n) -> new DayUsage(r.getObject(1, LocalDate.class), r.getInt(2), r.getInt(3))).list();
        var verdicts = jdbc.sql("select verdict, count(*) from trust_check where org_id = ? and at > now() - interval '30 days' group by verdict").param(orgId).query((r, n) -> new VerdictCount(Verdict.valueOf(r.getString(1)), r.getInt(2))).list();
        Integer latency = jdbc.sql("select round(avg(latency_ms))::int from trust_check where org_id = ? and at > now() - interval '30 days'").param(orgId).query(Integer.class).optional().orElse(null);
        return new Usage(q.used(), q.quota(), organizations.entitlements(orgId).plan(), latency, days, verdicts);
    }

    PageResult<CheckItem> history(UUID orgId, Verdict verdict, int page) {
        String v = verdict == null ? null : verdict.name();
        String where = " from trust_check t left join api_key k on k.id = t.key_id where t.org_id = :o and (cast(:v as text) is null or t.verdict = :v)";
        long total = jdbc.sql("select count(*)" + where).param("o", orgId).param("v", v).query(Long.class).single();
        var items = jdbc.sql("select t.*, k.name as key_name" + where + " order by t.at desc limit 20 offset :p").param("o", orgId).param("v", v).param("p", page * 20L)
            .query((r, n) -> {
                Timestamp at = r.getTimestamp("at");
                return new CheckItem(r.getObject("id", UUID.class), r.getString("kind"), r.getString("subject"), Verdict.valueOf(r.getString("verdict")), r.getDouble("score"), (Integer) r.getObject("amount_mad"), r.getString("key_name"), r.getBoolean("demo"), at.toInstant());
            }).list();
        return new PageResult<>(items, total, page, 20);
    }
}
