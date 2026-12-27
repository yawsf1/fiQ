package ma.fiq.protection.service;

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
import ma.fiq.protection.model.Dto.*;
import ma.fiq.protection.repository.IncidentRepository;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.HtmlUtils;

@Service
public class IncidentService {
    private static final Set<String> URGENT = Set.of("CALL_BANK_NOW", "ASK_RECALL", "BLOCK_CARD", "RECOVER_ACCOUNT", "DISCONNECT", "CHANGE_BANK_PASSWORD");
    private final IncidentRepository incidents;
    private final MessageSource messages;

    public IncidentService(IncidentRepository incidents, MessageSource messages) {
        this.incidents = incidents;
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
        incidents.create(id, userId, r);
        for (int i = 0; i < r.scenario().steps.size(); i++) incidents.addStep(id, r.scenario().steps.get(i), i);
        return get(userId, id);
    }

    public List<IncidentSummary> list(UUID userId) {
        return incidents.list(userId);
    }

    public IncidentView get(UUID userId, UUID id) {
        var steps = incidents.steps(id).stream().map(s -> step(s.code(), s.done())).toList();
        var evidence = incidents.evidence(id);
        return incidents.find(userId, id, steps, evidence).orElseThrow(ApiException::notFound);
    }

    private void own(UUID userId, UUID id) {
        incidents.lock(userId, id).orElseThrow(ApiException::notFound);
    }

    @Transactional
    public IncidentView update(UUID userId, UUID id, IncidentUpdate r) {
        own(userId, id);
        incidents.update(id, r);
        return get(userId, id);
    }

    @Transactional
    public IncidentView step(UUID userId, UUID id, String code, boolean done) {
        own(userId, id);
        if (incidents.setStep(id, code, done) == 0) throw ApiException.notFound();
        return get(userId, id);
    }

    @Transactional
    public IncidentView status(UUID userId, UUID id, boolean resolved) {
        own(userId, id);
        incidents.setStatus(id, resolved);
        return get(userId, id);
    }

    @Transactional
    public IncidentView addEvidence(UUID userId, UUID id, EvidenceRequest r) {
        own(userId, id);
        if (incidents.countEvidence(id) >= 50) throw new ApiException(ErrorCode.PLAN_LIMIT);
        incidents.addEvidence(id, r);
        return get(userId, id);
    }

    @Transactional
    public IncidentView removeEvidence(UUID userId, UUID id, UUID evidenceId) {
        own(userId, id);
        if (incidents.removeEvidence(id, evidenceId) == 0) throw ApiException.notFound();
        return get(userId, id);
    }

    @Transactional
    public void delete(UUID userId, UUID id) {
        own(userId, id);
        incidents.delete(id);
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
