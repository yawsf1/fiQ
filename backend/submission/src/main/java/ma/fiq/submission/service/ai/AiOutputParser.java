package ma.fiq.submission.service.ai;



import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import ma.fiq.common.text.Categories;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Treats model output as untrusted input: strict types, closed enums, bounded text, no links. */
public class AiOutputParser {
    public record Output(double score, String category, List<String> tactics, String explanation, String scam) {}

    /** @param callsItSafe the answer reassures about the message; the caller refuses that when fiQ found a risk */
    public record Answer(String topic, boolean onSubject, boolean callsItSafe, String text) {}

    private static final int MAX_EXPLANATION = 600;
    public static final Set<String> TACTICS = Set.of("ASKS_OTP", "ASKS_CREDENTIALS", "ASKS_MONEY", "IMPERSONATION", "URGENCY", "THREAT", "REWARD", "SECRECY", "SUSPICIOUS_LINK", "EMOTIONAL_PRESSURE");
    private final JsonMapper json;

    public AiOutputParser(JsonMapper json) {
        this.json = json;
    }

    private Optional<JsonNode> object(String raw) {
        if (raw == null || raw.length() > 8000) return Optional.empty();
        int start = raw.indexOf('{');
        int end = raw.lastIndexOf('}');
        if (start < 0 || end < start) return Optional.empty();
        try {
            return Optional.of(json.readTree(raw.substring(start, end + 1)));
        } catch (JacksonException e) {
            return Optional.empty();
        }
    }

    private static String clean(String text) {
        String s = text.replaceAll("(?i)(https?://|www\\.)\\S+", "").replaceAll("[<>`]", "").strip();
        return s.length() > MAX_EXPLANATION ? s.substring(0, MAX_EXPLANATION) + "…" : s;
    }

    /** An answer to a question: either the name of a checked answer, or a few sentences. */
    public Optional<Answer> answer(String raw, Set<String> topics) {
        return object(raw).flatMap(node -> {
            JsonNode topic = node.get("topic");
            JsonNode subject = node.get("on_subject");
            JsonNode safe = node.get("calls_it_safe");
            JsonNode text = node.get("answer");
            if (subject == null || !subject.isBoolean() || safe == null || !safe.isBoolean()) return Optional.empty();
            String known = topic != null && topic.isString() && topics.contains(topic.stringValue()) ? topic.stringValue() : null;
            String said = text != null && text.isString() ? clean(text.stringValue()) : "";
            return known == null && said.isEmpty() && subject.booleanValue() ? Optional.empty() : Optional.of(new Answer(known, subject.booleanValue(), safe.booleanValue(), said));
        });
    }

    /** @param scams the names the model was allowed to choose from */
    public Optional<Output> parse(String raw, List<String> scams) {
        JsonNode node = object(raw).orElse(null);
        if (node == null) return Optional.empty();
        JsonNode score = node.get("scam_probability");
        JsonNode category = node.get("category");
        JsonNode explanation = node.get("explanation");
        if (score == null || !score.isNumber() || category == null || !category.isString() || explanation == null || !explanation.isString()) return Optional.empty();
        double p = score.doubleValue();
        if (p < 0 || p > 1 || EnumSet.allOf(Categories.class).stream().noneMatch(c -> c.name().equals(category.stringValue()))) return Optional.empty();
        List<String> tactics = new ArrayList<>();
        JsonNode list = node.get("tactics");
        if (list != null && list.isArray()) {
            for (JsonNode t : list) if (t.isString() && TACTICS.contains(t.stringValue())) tactics.add(t.stringValue());
        }
        String text = clean(explanation.stringValue());
        if (text.isEmpty()) return Optional.empty();
        JsonNode scam = node.get("scam");
        String named = scam != null && scam.isString() && scams.contains(scam.stringValue()) ? scam.stringValue() : null;
        return Optional.of(new Output(p, category.stringValue(), tactics.stream().distinct().toList(), text, named));
    }
}
