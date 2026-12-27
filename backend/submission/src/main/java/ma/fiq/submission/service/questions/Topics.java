package ma.fiq.submission.service.questions;



import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import ma.fiq.common.text.ScamLibrary;
import ma.fiq.common.text.TextNormalizer;

/**
 * Recognises what somebody asks after a result, in any of the languages of fiQ, by comparing the question with examples of
 * questions.txt. Runs in this service in a few milliseconds and for free, so the language model only gets the unusual ones.
 */
public final class Topics {
    /** Below this, fiQ would rather not answer than answer another question; chosen on the development half of the test questions. */
    public static final double ALIKE = 0.42;
    /** The next topic must be this much further away. */
    public static final double APART = 0.04;
    private static final String GENERAL = "WHAT_NOW";
    private static final int VARIANTS = 40;
    private static final Pattern SPLIT = Pattern.compile("[^\\p{L}\\p{N}]+");

    public record Guess(String topic, double similarity, double margin) {}

    private record Example(String topic, Map<String, Double> clues) {}

    private final List<Example> examples = new ArrayList<>();
    private final Map<String, Double> rarity = new HashMap<>();
    private final Set<String> names = new TreeSet<>();

    public Topics() {
        record Line(String topic, Set<String> clues) {}
        List<Line> lines = ScamLibrary.questions(VARIANTS).stream().map(e -> new Line(e.family(), clues(e.text()))).toList();
        Map<String, Set<String>> topics = new HashMap<>();
        for (Line l : lines) {
            names.add(l.topic);
            for (String c : l.clues) topics.computeIfAbsent(c, k -> new java.util.HashSet<>()).add(l.topic);
        }
        // A clue found under every topic ("did", "the") says nothing about which one is meant.
        topics.forEach((c, t) -> rarity.put(c, Math.log(1 + (double) names.size() / t.size())));
        for (Line l : lines) examples.add(new Example(l.topic, weigh(l.clues)));
    }

    /** Names of the checked answers. */
    public Set<String> names() {
        return names;
    }

    private static Set<String> clues(String raw) {
        String text = TextNormalizer.normalize(raw).replaceAll("\\d{2,}", "#");
        String[] words = SPLIT.split(text.strip());
        Set<String> out = new TreeSet<>();
        for (int i = 0; i < words.length; i++) {
            if (words[i].isEmpty()) continue;
            out.add("w " + words[i]);
            if (i > 0) out.add("b " + words[i - 1] + " " + words[i]);
            String padded = "<" + words[i] + ">";
            for (int k = 0; k + 4 <= padded.length(); k++) out.add("g " + padded.substring(k, k + 4));
        }
        for (String bone : SPLIT.split(TextNormalizer.skeleton(text))) if (bone.length() > 1) out.add("k " + bone);
        return out;
    }

    private Map<String, Double> weigh(Set<String> clues) {
        double unseen = Math.log(1 + (double) names.size());
        Map<String, Double> out = new HashMap<>();
        for (String c : clues) out.put(c, rarity.getOrDefault(c, unseen) * (c.startsWith("g") ? 0.5 : 1));
        double length = Math.sqrt(out.values().stream().mapToDouble(v -> v * v).sum());
        out.replaceAll((c, v) -> v / length);
        return out;
    }

    public Guess closest(String question) {
        Map<String, Double> asked = weigh(clues(question));
        Map<String, Double> best = new HashMap<>();
        for (Example e : examples) {
            double sum = 0;
            for (var c : asked.entrySet()) sum += c.getValue() * e.clues.getOrDefault(c.getKey(), 0.0);
            best.merge(e.topic, sum, Math::max);
        }
        var ranked = best.entrySet().stream().sorted(Map.Entry.<String, Double>comparingByValue().reversed()).limit(3).collect(Collectors.toCollection(ArrayList::new));
        // "I gave him the code, what do I do?" says more than "what do I do?": the precise topic wins when it is close enough.
        if (ranked.get(0).getKey().equals(GENERAL) && ranked.get(1).getValue() >= ALIKE) ranked.remove(0);
        else if (ranked.get(1).getKey().equals(GENERAL)) ranked.remove(1);
        return new Guess(ranked.get(0).getKey(), ranked.get(0).getValue(), ranked.get(0).getValue() - ranked.get(1).getValue());
    }

    public Optional<String> of(String question) {
        Guess g = closest(question);
        return g.similarity >= ALIKE && g.margin >= APART ? Optional.of(g.topic) : Optional.empty();
    }
}
