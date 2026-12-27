package ma.fiq.submission.service.analysis;



import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import ma.fiq.common.text.Lexicon;
import ma.fiq.common.text.Lexicon.Concept;
import ma.fiq.common.text.TextNormalizer;

/**
 * fiQ's own reader: a logistic regression over words, word pairs, letter groups, Darija consonant skeletons and the
 * concepts of {@link Lexicon} and {@link Moves}. It answers in under a millisecond, costs nothing and never leaves this service, so the
 * language model is only asked when this one hesitates. Trained by {@code scripts/test.sh train}.
 */
public final class PatternModel {
    public static final int SIZE = 1 << 18;
    private static final Pattern LINK = Pattern.compile("(?i)(?:https?://|www\\.)\\S+|(?:[a-z0-9-]+\\.)+[a-z]{2,}(?:/\\S*)?");
    private static final Pattern LONG_NUMBER = Pattern.compile("(?<![\\p{L}\\d])\\+?\\d(?:[ .-]?\\d){7,}(?![\\p{L}\\d])");
    private static final Pattern MONEY = Pattern.compile("(?<![\\p{L}\\d])\\d[\\d ]*(?:[.,]\\d+)? ?(?:dhs?|mad|dirhams?|درهم|دراهم|ريال|euros?|€|\\$|dollars?|usd|btc|usdt|دولار|اورو)(?![a-z])");
    private static final Pattern NUMBER = Pattern.compile("(?<![\\p{L}\\d])\\d+(?![\\p{L}\\d])");
    private static final Pattern SPLIT = Pattern.compile("[^\\p{L}\\p{N}]+");

    private final byte[] weights;
    private final float scale;
    private final float bias;

    public PatternModel(byte[] weights, float scale, float bias) {
        this.weights = weights;
        this.scale = scale;
        this.bias = bias;
    }

    public static PatternModel load() {
        try (InputStream file = PatternModel.class.getResourceAsStream("/pattern-model.bin.gz"); var in = new java.io.DataInputStream(new java.util.zip.GZIPInputStream(file))) {
            float scale = in.readFloat();
            float bias = in.readFloat();
            byte[] weights = in.readNBytes(SIZE);
            if (weights.length != SIZE) throw new IOException("truncated model");
            return new PatternModel(weights, scale, bias);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** How much this reads like the scams it learned from, 0 to 1. */
    public double score(String raw) {
        int[] f = features(raw);
        if (f.length == 0) return 0.5;
        double sum = 0;
        for (int i : f) sum += weights[i];
        return 1 / (1 + Math.exp(-(bias + scale * sum / Math.sqrt(f.length))));
    }

    /** Amounts, numbers and addresses become placeholders: their presence matters, their value does not. */
    public static int[] features(String raw) {
        String text = TextNormalizer.normalize(LINK.matcher(raw).replaceAll(" xurl "));
        Set<Integer> out = new HashSet<>();
        Map<Concept, String> concepts = Lexicon.find(TextNormalizer.normalize(raw));
        List<String> names = concepts.keySet().stream().map(Enum::name).sorted().collect(Collectors.toCollection(java.util.ArrayList::new));
        Moves.find(text).forEach(m -> names.add(m.name()));
        if (text.contains("xurl")) names.add("URL");
        if (LONG_NUMBER.matcher(text).find()) names.add("CONTACT");
        List<Double> sums = MONEY.matcher(text).results().map(m -> Double.parseDouble(m.group().replaceAll("\\D", ""))).toList();
        if (!sums.isEmpty()) names.add("AMOUNT");
        if (sums.size() > 1 && sums.get(1) >= 3 * sums.get(0)) names.add("LARGER_SECOND");
        for (int i = 0; i < names.size(); i++) {
            add(out, "c:" + names.get(i));
            for (int j = i + 1; j < names.size(); j++) add(out, "cc:" + names.get(i) + "+" + names.get(j));
        }
        text = LONG_NUMBER.matcher(text).replaceAll(" xcontact ");
        text = MONEY.matcher(text).replaceAll(" xamount ");
        text = NUMBER.matcher(text).replaceAll(" xnumber ");
        String[] words = Arrays.stream(SPLIT.split(text)).filter(w -> !w.isEmpty()).toArray(String[]::new);
        for (int i = 0; i < words.length; i++) {
            add(out, "w:" + words[i]);
            if (i > 0) add(out, "b:" + words[i - 1] + " " + words[i]);
            if (i > 1) add(out, "s:" + words[i - 2] + " " + words[i]);
            String padded = "<" + words[i] + ">";
            if (!words[i].startsWith("x")) for (int n = 4; n <= 5; n++) for (int k = 0; k + n <= padded.length(); k++) add(out, "g:" + padded.substring(k, k + n));
        }
        String[] bones = SPLIT.split(TextNormalizer.skeleton(text));
        for (int i = 0; i < bones.length; i++) {
            if (bones[i].length() > 1) add(out, "k:" + bones[i]);
            if (i > 0) add(out, "kk:" + bones[i - 1] + " " + bones[i]);
        }
        return out.stream().mapToInt(Integer::intValue).sorted().toArray();
    }

    private static void add(Set<Integer> out, String feature) {
        int h = 0;
        for (int i = 0; i < feature.length(); i++) h = (h ^ feature.charAt(i)) * 0x01000193;
        h ^= h >>> 15;
        out.add((h * 0x2c1b3c6d >>> 8) & (SIZE - 1));
    }
}
