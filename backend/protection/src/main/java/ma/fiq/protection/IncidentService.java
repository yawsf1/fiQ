package ma.fiq.protection;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import ma.fiq.common.FiqCommon;
import ma.fiq.common.error.ApiException;
import ma.fiq.common.error.ErrorCode;
import ma.fiq.protection.Dto.*;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.HtmlUtils;

@Service
public class IncidentService {
    private static final Set<String> URGENT = Set.of("CALL_BANK_NOW", "ASK_RECALL", "BLOCK_CARD", "RECOVER_ACCOUNT", "DISCONNECT", "CHANGE_BANK_PASSWORD");
    private final JdbcClient jdbc;
    private final MessageSource messages;

    IncidentService(JdbcClient jdbc, MessageSource messages) {
        this.jdbc = jdbc;
        this.messages = messages;
    }

    private String text(String key, Object... args) {
        return messages.getMessage(key, args, LocaleContextHolder.getLocale());
    }

    private Step step(String code, boolean done) {
        return new Step(code, text("step." + code + ".title"), text("step." + code + ".detail"), URGENT.contains(code), done);
    }

    public PlanPreview preview(Scenario s) {
        return new PlanPreview(s, s.steps.stream().map(c -> step(c, false)).toList());
    }

    @Transactional
    public IncidentView create(UUID userId, IncidentRequest r) {
        UUID id = UUID.randomUUID();
        jdbc.sql("insert into incident(id, user_id, scenario, occurred_at, amount_mad, submission_id) values (?, ?, ?, ?, ?, ?)")
            .params(id, userId, r.scenario().name(), ts(r.occurredAt()), r.amountMad(), r.submissionId()).update();
        for (int i = 0; i < r.scenario().steps.size(); i++) jdbc.sql("insert into incident_step(incident_id, code, position) values (?, ?, ?)").params(id, r.scenario().steps.get(i), i).update();
        return get(userId, id);
    }

    private static Timestamp ts(Instant i) {
        return i == null ? null : Timestamp.from(i);
    }

    private static Instant instant(Timestamp t) {
        return t == null ? null : t.toInstant();
    }

    public List<IncidentSummary> list(UUID userId) {
        return jdbc.sql("select i.id, i.scenario, i.status, count(s.done_at), count(s.code), i.created_at from incident i join incident_step s on s.incident_id = i.id where i.user_id = ? group by i.id order by i.created_at desc limit 50").param(userId)
            .query((r, n) -> new IncidentSummary(r.getObject(1, UUID.class), Scenario.valueOf(r.getString(2)), r.getString(3), r.getInt(4), r.getInt(5), r.getTimestamp(6).toInstant())).list();
    }

    public IncidentView get(UUID userId, UUID id) {
        var steps = jdbc.sql("select code, done_at is not null from incident_step where incident_id = ? order by position").param(id).query((r, n) -> step(r.getString(1), r.getBoolean(2))).list();
        var evidence = jdbc.sql("select id, type, detail, happened_at from evidence where incident_id = ? order by coalesce(happened_at, created_at)").param(id)
            .query((r, n) -> new Evidence(r.getObject(1, UUID.class), EvidenceType.valueOf(r.getString(2)), r.getString(3), instant(r.getTimestamp(4)))).list();
        return jdbc.sql("select * from incident where id = ? and user_id = ?").params(id, userId)
            .query((r, n) -> new IncidentView(id, Scenario.valueOf(r.getString("scenario")), r.getString("status"), instant(r.getTimestamp("occurred_at")), (Integer) r.getObject("amount_mad"), r.getString("notes"),
                r.getObject("submission_id", UUID.class), steps, evidence, r.getTimestamp("created_at").toInstant())).optional().orElseThrow(ApiException::notFound);
    }

    private void own(UUID userId, UUID id) {
        jdbc.sql("select id from incident where id = ? and user_id = ? for update").params(id, userId).query(UUID.class).optional().orElseThrow(ApiException::notFound);
    }

    @Transactional
    public IncidentView update(UUID userId, UUID id, IncidentUpdate r) {
        own(userId, id);
        jdbc.sql("update incident set occurred_at = ?, amount_mad = ?, notes = ? where id = ?").params(ts(r.occurredAt()), r.amountMad(), r.notes(), id).update();
        return get(userId, id);
    }

    @Transactional
    public IncidentView step(UUID userId, UUID id, String code, boolean done) {
        own(userId, id);
        if (jdbc.sql("update incident_step set done_at = case when ? then coalesce(done_at, now()) end where incident_id = ? and code = ?").params(done, id, code).update() == 0) throw ApiException.notFound();
        return get(userId, id);
    }

    @Transactional
    public IncidentView status(UUID userId, UUID id, boolean resolved) {
        own(userId, id);
        jdbc.sql("update incident set status = ? where id = ?").params(resolved ? "RESOLVED" : "OPEN", id).update();
        return get(userId, id);
    }

    @Transactional
    public IncidentView addEvidence(UUID userId, UUID id, EvidenceRequest r) {
        own(userId, id);
        if (jdbc.sql("select count(*) from evidence where incident_id = ?").param(id).query(Integer.class).single() >= 50) throw new ApiException(ErrorCode.PLAN_LIMIT);
        jdbc.sql("insert into evidence(id, incident_id, type, detail, happened_at) values (?, ?, ?, ?, ?)").params(UUID.randomUUID(), id, r.type().name(), r.detail().strip(), ts(r.happenedAt())).update();
        return get(userId, id);
    }

    @Transactional
    public IncidentView removeEvidence(UUID userId, UUID id, UUID evidenceId) {
        own(userId, id);
        if (jdbc.sql("delete from evidence where id = ? and incident_id = ?").params(evidenceId, id).update() == 0) throw ApiException.notFound();
        return get(userId, id);
    }

    @Transactional
    public void delete(UUID userId, UUID id) {
        own(userId, id);
        jdbc.sql("delete from incident where id = ?").param(id).update();
    }

    /** A self-contained printable page. Browsers shape Arabic correctly, which server-side PDF libraries do not. */
    public String summary(UUID userId, String name, UUID id) {
        IncidentView i = get(userId, id);
        Locale locale = LocaleContextHolder.getLocale();
        var date = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.LONG, FormatStyle.SHORT).withLocale(FiqCommon.arabic(locale) ? Locale.forLanguageTag("ar-MA") : locale).withZone(ZoneId.of("Africa/Casablanca"));
        StringBuilder rows = new StringBuilder();
        for (Evidence e : i.evidence()) {
            rows.append("<tr><td>").append(e.happenedAt() == null ? "—" : date.format(e.happenedAt())).append("</td><td>").append(text("evidence." + e.type())).append("</td><td dir=auto>").append(HtmlUtils.htmlEscape(e.detail())).append("</td></tr>");
        }
        StringBuilder steps = new StringBuilder();
        for (Step s : i.steps()) steps.append("<li>").append(s.done() ? "☑ " : "☐ ").append(HtmlUtils.htmlEscape(s.title())).append("</li>");
        return """
            <!doctype html><html lang="%s" dir="%s"><head><meta charset="utf-8"><title>%s</title><style>
            body{font:16px/1.6 system-ui,"Noto Sans Arabic",Tahoma,sans-serif;color:#0b1b33;max-width:760px;margin:40px auto;padding:0 24px}h1{font-size:26px}h2{font-size:18px;margin-top:28px}
            table{width:100%%;border-collapse:collapse}td,th{border:1px solid #c9d2e3;padding:8px;text-align:start;vertical-align:top;overflow-wrap:anywhere}ul{list-style:none;padding:0}.note{color:#55607f;font-size:14px}</style></head><body>
            <h1>%s</h1><p class="note">%s</p>
            <table><tr><th>%s</th><td>%s</td></tr><tr><th>%s</th><td>%s</td></tr><tr><th>%s</th><td>%s</td></tr><tr><th>%s</th><td>%s</td></tr></table>
            <h2>%s</h2><p dir=auto>%s</p><h2>%s</h2><table>%s</table><h2>%s</h2><ul>%s</ul><p class="note">%s</p></body></html>""".formatted(
            locale.getLanguage(), FiqCommon.arabic(locale) ? "rtl" : "ltr", text("summary.title"), text("summary.title"), text("summary.generated", date.format(Instant.now())),
            text("summary.person"), HtmlUtils.htmlEscape(name), text("summary.what"), text("scenario." + i.scenario()),
            text("summary.when"), i.occurredAt() == null ? "—" : date.format(i.occurredAt()), text("summary.amount"), i.amountMad() == null ? "—" : "<bdi>" + i.amountMad() + " MAD</bdi>",
            text("summary.notes"), i.notes() == null || i.notes().isBlank() ? "—" : HtmlUtils.htmlEscape(i.notes()).replace("\n", "<br>"),
            text("summary.evidence"), rows.isEmpty() ? "<tr><td>—</td></tr>" : rows, text("summary.steps"), steps, text("summary.disclaimer"));
    }
}
