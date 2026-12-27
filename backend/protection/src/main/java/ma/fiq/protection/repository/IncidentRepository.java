package ma.fiq.protection.repository;



import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import ma.fiq.protection.model.Dto.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class IncidentRepository {
    private final JdbcClient jdbc;

    public IncidentRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    private static Timestamp ts(Instant i) {
        return i == null ? null : Timestamp.from(i);
    }

    private static Instant instant(Timestamp t) {
        return t == null ? null : t.toInstant();
    }

    public record StoredStep(String code, boolean done) {}

    public void create(UUID id, UUID userId, IncidentRequest r) {
        jdbc.sql("insert into incident(id, user_id, scenario, occurred_at, amount_mad, submission_id) values (?, ?, ?, ?, ?, ?)")
            .params(id, userId, r.scenario().name(), ts(r.occurredAt()), r.amountMad(), r.submissionId()).update();
    }

    public void addStep(UUID incidentId, String code, int position) {
        jdbc.sql("insert into incident_step(incident_id, code, position) values (?, ?, ?)").params(incidentId, code, position).update();
    }

    public List<IncidentSummary> list(UUID userId) {
        return jdbc.sql("select i.id, i.scenario, i.status, count(s.done_at), count(s.code), i.created_at from incident i join incident_step s on s.incident_id = i.id where i.user_id = ? group by i.id order by i.created_at desc limit 50").param(userId)
            .query((r, n) -> new IncidentSummary(r.getObject(1, UUID.class), Scenario.valueOf(r.getString(2)), r.getString(3), r.getInt(4), r.getInt(5), r.getTimestamp(6).toInstant())).list();
    }

    public List<StoredStep> steps(UUID incidentId) {
        return jdbc.sql("select code, done_at is not null from incident_step where incident_id = ? order by position").param(incidentId).query((r, n) -> new StoredStep(r.getString(1), r.getBoolean(2))).list();
    }

    public List<Evidence> evidence(UUID incidentId) {
        return jdbc.sql("select id, type, detail, happened_at from evidence where incident_id = ? order by coalesce(happened_at, created_at)").param(incidentId)
            .query((r, n) -> new Evidence(r.getObject(1, UUID.class), EvidenceType.valueOf(r.getString(2)), r.getString(3), instant(r.getTimestamp(4)))).list();
    }

    public Optional<IncidentView> find(UUID userId, UUID id, List<Step> steps, List<Evidence> evidence) {
        return jdbc.sql("select * from incident where id = ? and user_id = ?").params(id, userId)
            .query((r, n) -> new IncidentView(id, Scenario.valueOf(r.getString("scenario")), r.getString("status"), instant(r.getTimestamp("occurred_at")), (Integer) r.getObject("amount_mad"), r.getString("notes"),
                r.getObject("submission_id", UUID.class), steps, evidence, r.getTimestamp("created_at").toInstant())).optional();
    }

    public Optional<UUID> lock(UUID userId, UUID id) {
        return jdbc.sql("select id from incident where id = ? and user_id = ? for update").params(id, userId).query(UUID.class).optional();
    }

    public void update(UUID id, IncidentUpdate r) {
        jdbc.sql("update incident set occurred_at = ?, amount_mad = ?, notes = ? where id = ?").params(ts(r.occurredAt()), r.amountMad(), r.notes(), id).update();
    }

    public int setStep(UUID id, String code, boolean done) {
        return jdbc.sql("update incident_step set done_at = case when ? then coalesce(done_at, now()) end where incident_id = ? and code = ?").params(done, id, code).update();
    }

    public void setStatus(UUID id, boolean resolved) {
        jdbc.sql("update incident set status = ? where id = ?").params(resolved ? "RESOLVED" : "OPEN", id).update();
    }

    public int countEvidence(UUID incidentId) {
        return jdbc.sql("select count(*) from evidence where incident_id = ?").param(incidentId).query(Integer.class).single();
    }

    public void addEvidence(UUID incidentId, EvidenceRequest r) {
        jdbc.sql("insert into evidence(id, incident_id, type, detail, happened_at) values (?, ?, ?, ?, ?)").params(UUID.randomUUID(), incidentId, r.type().name(), r.detail().strip(), ts(r.happenedAt())).update();
    }

    public int removeEvidence(UUID incidentId, UUID evidenceId) {
        return jdbc.sql("delete from evidence where id = ? and incident_id = ?").params(evidenceId, incidentId).update();
    }

    public void delete(UUID id) {
        jdbc.sql("delete from incident where id = ?").param(id).update();
    }
}
