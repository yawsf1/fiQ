package ma.fiq.trust.repository;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import ma.fiq.trust.model.Dto.*;
import ma.fiq.trust.model.Pattern;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Every check a bank asked for. Payments are among them, which is how the network sees a pattern. */
@Repository
public class CheckRepository {
    private final JdbcClient jdbc;

    public CheckRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    private static final String HISTORY = " from trust_check t left join api_key k on k.id = t.key_id where t.org_id = :o and (cast(:v as text) is null or t.verdict = :v)";

    private static final String WINDOW = "interval '2 hours'";

    /** An account the network has known for longer than this is an established shop or person, not a fresh mule. */
    private static final String NEW_FOR = "interval '48 hours'";

    private static final String EXPOSURE = "interval '30 days'";

    /** A bank whose customers paid an account. */
    public record Exposed(UUID org, int payments, long amount, Timestamp last) {}

    public Pattern pattern(String beneficiary, String self) {
        return jdbc.sql("""
            select count(distinct coalesce(payer, org_id::text)) filter (where recent and coalesce(payer, org_id::text) <> :self), count(distinct org_id) filter (where recent and coalesce(payer, org_id::text) <> :self), coalesce(min(at) > now() - %s, false)
            from (select payer, org_id, at, at > now() - %s as recent from trust_check where beneficiary = :b and counts) t""".formatted(NEW_FOR, WINDOW))
            .param("self", self).param("b", beneficiary).query((r, n) -> new Pattern(r.getInt(1), r.getInt(2), r.getBoolean(3))).single();
    }

    public List<Exposed> exposed(String beneficiary) {
        return jdbc.sql("select org_id, count(*), sum(amount_mad), max(at) from trust_check where beneficiary = ? and kind = 'TRANSACTION' and decision <> 'HOLD' and at > now() - " + EXPOSURE + " group by org_id").param(beneficiary)
            .query((r, n) -> new Exposed(r.getObject(1, UUID.class), r.getInt(2), r.getLong(3), r.getTimestamp(4))).list();
    }

    public List<MonthCount> months() {
        return jdbc.sql("""
            select date_trunc('month', at)::date, count(*), count(*) filter (where decision <> 'ALLOW') from trust_check where counts and kind = 'TRANSACTION' and at > date_trunc('month', now()) - interval '35 months' group by 1 order by 1""")
            .query((r, n) -> new MonthCount(r.getObject(1, LocalDate.class), r.getInt(2), r.getInt(3))).list();
    }

    public Network network(int raised, List<MonthCount> months) {
        return jdbc.sql("""
            select count(distinct org_id), count(*), count(*) filter (where decision = 'WARN'), count(*) filter (where decision = 'HOLD'), coalesce(sum(amount_mad) filter (where decision = 'HOLD'), 0), count(*) filter (where demo)
            from trust_check where counts and kind = 'TRANSACTION'""")
            .query((r, n) -> new Network(r.getInt(1), r.getLong(2), r.getLong(3), r.getLong(4), r.getLong(5), raised, r.getLong(2) - r.getLong(6), months)).single();
    }

    public void add(UUID id, UUID orgId, UUID keyId, String kind, String subject, Verdict verdict, double score, Integer amount, int latencyMs, String beneficiary, String payer, String decision, boolean counts) {
        jdbc.sql("insert into trust_check(id, org_id, key_id, kind, subject, verdict, score, amount_mad, latency_ms, beneficiary, payer, decision, counts) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")
            .params(id, orgId, keyId, kind, subject, verdict.name(), score, amount, latencyMs,
                beneficiary, payer, decision, counts).update();
    }

    public Prevented prevented(UUID orgId) {
        return jdbc.sql("""
            select count(*) filter (where decision = 'HOLD'), count(*) filter (where decision = 'WARN'), coalesce(sum(amount_mad) filter (where decision = 'HOLD'), 0)
            from trust_check where org_id = ? and kind = 'TRANSACTION' and at > now() - interval '30 days'""").param(orgId)
            .query((r, n) -> new Prevented(r.getInt(1), r.getInt(2), r.getLong(3))).single();
    }

    public List<DayUsage> days(UUID orgId) {
        return jdbc.sql("""
            select g.day::date, count(t.id), count(t.id) filter (where t.verdict <> 'NO_KNOWN_RISK') from generate_series(current_date - 29, current_date, interval '1 day') g(day)
            left join trust_check t on t.org_id = ? and t.at >= g.day and t.at < g.day + interval '1 day' group by 1 order by 1""").param(orgId).query((r, n) -> new DayUsage(r.getObject(1, LocalDate.class), r.getInt(2), r.getInt(3))).list();
    }

    public List<VerdictCount> verdicts(UUID orgId) {
        return jdbc.sql("select verdict, count(*) from trust_check where org_id = ? and at > now() - interval '30 days' group by verdict").param(orgId).query((r, n) -> new VerdictCount(Verdict.valueOf(r.getString(1)), r.getInt(2))).list();
    }

    public Optional<Integer> averageLatency(UUID orgId) {
        return jdbc.sql("select round(avg(latency_ms))::int from trust_check where org_id = ? and at > now() - interval '30 days'").param(orgId).query(Integer.class).optional();
    }

    public long count(UUID orgId, String verdict) {
        return jdbc.sql("select count(*)" + HISTORY).param("o", orgId).param("v", verdict).query(Long.class).single();
    }

    public List<CheckItem> page(UUID orgId, String verdict, int page) {
        return jdbc.sql("select t.*, k.name as key_name" + HISTORY + " order by t.at desc limit 20 offset :p").param("o", orgId).param("v", verdict).param("p", page * 20L)
            .query((r, n) -> {
                Timestamp at = r.getTimestamp("at");
                return new CheckItem(r.getObject("id", UUID.class), r.getString("kind"), r.getString("subject"), Verdict.valueOf(r.getString("verdict")), r.getDouble("score"), (Integer) r.getObject("amount_mad"), r.getString("key_name"), r.getBoolean("demo"), at.toInstant());
            }).list();
    }
}
