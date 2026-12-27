package ma.fiq.trust.repository;



import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import ma.fiq.trust.model.Dto.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class PaymentAlertRepository {
    private final JdbcClient jdbc;

    public PaymentAlertRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    private static final String FOUND = " from payment_alert where org_id = :o and (not :open or handled_at is null)";

    private static AlertView view(ResultSet r, int n) throws SQLException {
        Timestamp handled = r.getTimestamp("handled_at");
        String outcome = r.getString("outcome");
        return new AlertView(r.getObject("id", UUID.class), r.getString("subject"), Verdict.valueOf(r.getString("verdict")), r.getInt("payments"), r.getLong("amount_mad"), r.getTimestamp("last_paid").toInstant(),
            outcome == null ? null : Outcome.valueOf(outcome), r.getString("handled_by"), handled == null ? null : handled.toInstant(), r.getBoolean("demo"), r.getTimestamp("created_at").toInstant());
    }

    public int raise(UUID orgId, String beneficiary, String subject, Verdict verdict, int payments, long amount, Timestamp last) {
        return jdbc.sql("""
            insert into payment_alert(id, org_id, beneficiary, subject, verdict, payments, amount_mad, last_paid) values (?, ?, ?, ?, ?, ?, ?, ?)
            on conflict (org_id, beneficiary) do update set verdict = excluded.verdict, payments = excluded.payments, amount_mad = excluded.amount_mad, last_paid = excluded.last_paid,
                outcome = null, handled_by = null, handled_at = null, created_at = now()
            where payment_alert.payments < excluded.payments or (payment_alert.verdict = 'HIGH_RISK' and excluded.verdict = 'CONFIRMED_CAMPAIGN')""")
            .params(UUID.randomUUID(), orgId, beneficiary, subject, verdict.name(), payments, amount, last).update();
    }

    public long count(UUID orgId, boolean open) {
        return jdbc.sql("select count(*)" + FOUND).param("o", orgId).param("open", open).query(Long.class).single();
    }

    public List<AlertView> page(UUID orgId, boolean open, int page) {
        return jdbc.sql("select *" + FOUND + " order by handled_at is not null, created_at desc limit 20 offset :p").param("o", orgId).param("open", open).param("p", page * 20L).query(PaymentAlertRepository::view).list();
    }

    public Optional<AlertView> handle(UUID orgId, UUID id, Outcome outcome, String by) {
        return jdbc.sql("update payment_alert set outcome = ?, handled_by = ?, handled_at = now() where id = ? and org_id = ? and handled_at is null returning *").params(outcome.name(), by, id, orgId)
            .query(PaymentAlertRepository::view).optional();
    }

    public boolean exists(UUID orgId, UUID id) {
        return jdbc.sql("select exists(select 1 from payment_alert where id = ? and org_id = ?)").params(id, orgId).query(Boolean.class).single();
    }

    public int countAll() {
        return jdbc.sql("select count(*) from payment_alert").query(Integer.class).single();
    }
}
