package ma.fiq.submission.service;

import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import ma.fiq.common.text.Indicators;
import ma.fiq.submission.model.Dto.*;
import ma.fiq.submission.repository.AllowanceRepository;
import ma.fiq.submission.service.ai.AiRouter;
import ma.fiq.submission.service.questions.Topics;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Answers questions about a checked message. fiQ's own answers come first: they are checked, immediate and free. The language model
 * gets the rest, within a daily allowance, and may not contradict the result. Questions are never stored.
 */
@Service
public class QuestionService {
    private static final Set<Risk> RISKY = Set.of(Risk.ELEVATED, Risk.HIGH, Risk.CONFIRMED_CAMPAIGN);
    /** What the person says happened, and the first-aid page for it. */
    private static final Map<String, String> SCENARIOS = Map.of("GAVE_CODE", "CODE_SHARED", "GAVE_BANK_DETAILS", "BANK_DETAILS_SHARED", "PAID", "MONEY_SENT", "MONEY_BACK", "MONEY_SENT",
        "OPENED_LINK", "LINK_OPENED", "INSTALLED", "FILE_DOWNLOADED", "GAVE_ID", "PERSONAL_DATA_SHARED", "REPLIED", "CONTACTED_SUSPECT");
    private static final int MESSAGE_SENT = 700;
    private static final String VISITORS = "visitors";

    private final Topics topics = new Topics();
    private final AiRouter ai;
    private final AllowanceRepository allowances;
    private final Answers answers;
    private final int perPerson;
    private final int visitors;

    public QuestionService(AiRouter ai, AllowanceRepository allowances, Answers answers, @Value("${fiq.ai.questions-per-person}") int perPerson, @Value("${fiq.ai.questions-by-visitors}") int visitors) {
        this.ai = ai;
        this.allowances = allowances;
        this.answers = answers;
        this.perPerson = perPerson;
        this.visitors = visitors;
    }

    /** @param who pseudonym of the person, or null for visitors, who share one allowance */
    public QuestionAnswer answer(String message, Analysis a, String question, String locale, String who) {
        answers.count(Answers.QUESTION);
        QuestionAnswer own = topics.of(question).map(QuestionService::checked).orElse(null);
        if (own != null) return own;
        String text = mask(message);
        String facts = "fiQ's result: " + a.risk() + ", " + (a.scam() == null ? a.category() : a.scam()) + "\nSigns: " + a.signals().stream().filter(s -> s.weight() > 0).map(Signal::code).limit(6).collect(Collectors.joining(", "))
            + "\nAdvice given: " + String.join(", ", a.actions());
        var model = ai.answer(text.length() > MESSAGE_SENT ? text.substring(0, MESSAGE_SENT) : text, mask(question), facts, locale, topics.names(), () -> allowed(who == null ? VISITORS : who)).orElse(null);
        if (model == null) return new QuestionAnswer("UNSURE", null, null, false);
        if (!model.onSubject()) return new QuestionAnswer("OFF_SUBJECT", null, null, true);
        if (model.topic() != null) return checked(model.topic());
        // A message can be written to win over a model. It must not talk someone out of a warning.
        if (model.callsItSafe() && RISKY.contains(a.risk())) return new QuestionAnswer("UNSURE", null, null, false);
        return new QuestionAnswer("AI", model.text(), null, true);
    }

    /** Unlike the check itself, an answer never needs a phone number, so these are hidden too. */
    private static String mask(String text) {
        return Indicators.redact(text).replaceAll("(?<![\\d\\p{L}])(?:\\+|00)?\\d(?:[ .-]?\\d){8,13}(?!\\d)", "[phone]");
    }

    private static QuestionAnswer checked(String topic) {
        return new QuestionAnswer(topic, null, SCENARIOS.get(topic), false);
    }

    /** Takes one answer from today's allowance, or refuses. One statement, so parallel questions cannot share the last one. */
    private boolean allowed(String who) {
        return allowances.take(who, who.equals(VISITORS) ? visitors : perPerson).isPresent();
    }
}
