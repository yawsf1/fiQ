package ma.fiq.submission.service.analysis;



import static org.assertj.core.api.Assertions.assertThat;

import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.zip.GZIPOutputStream;
import ma.fiq.common.text.ScamLibrary;
import org.junit.jupiter.api.Test;

/**
 * Teaches {@link PatternModel} from the library and the development half of ai-evaluation.txt, never from the held-out half.
 * First estimates it honestly: whole families are left out of training and then scored, so a good result means it
 * recognises kinds of scam it was never shown. Not named *Test on purpose: started by {@code scripts/test.sh train}.
 */
class PatternModelTraining {
    private static final int VARIANTS = 12;
    private static final double PATTERN_WEIGHT = 8;
    private static final int STEPS = 500;
    /** Weak on purpose: stronger values forget the rare words that give unfamiliar scams away. Chosen on families left out. */
    private static final double RESTRAINT = 2e-6;
    private static final int FOLDS = 6;

    /** @param line where it was written: variants of one line share it */
    private record Sample(String family, String line, boolean scam, double weight, int[] features, String text) {}

    @Test
    void train() throws IOException {
        List<Sample> samples = new ArrayList<>();
        // Every line of the library counts alike, however many variants it has: ten differently built sentences teach more than one sentence ten times.
        for (var entries : List.of(ScamLibrary.scams(VARIANTS), ScamLibrary.ordinary(VARIANTS))) {
            Map<Integer, Long> variants = entries.stream().collect(Collectors.groupingBy(ScamLibrary.Entry::pattern, Collectors.counting()));
            samples.addAll(entries.parallelStream().map(x -> new Sample(x.family(), x.category().equals("NONE") + " " + x.pattern(), !x.category().equals("NONE"), PATTERN_WEIGHT / variants.get(x.pattern()), PatternModel.features(x.text()), x.text())).toList());
        }
        int library = samples.size();
        try (var in = getClass().getResourceAsStream("/ai-evaluation.txt")) {
            int n = 0;
            for (String line : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\n")) {
                String[] p = line.split("\\|", 5);
                if (line.startsWith("DEV|")) samples.add(new Sample("dev" + n % 40, "dev" + n++, p[2].equals("SCAM"), PATTERN_WEIGHT, PatternModel.features(p[4]), p[4]));
            }
        }
        var out = new StringBuilder(String.format("samples %d (library %d), scam %d%n", samples.size(), library, samples.stream().filter(Sample::scam).count()));

        List<String> families = samples.stream().map(Sample::family).distinct().sorted().collect(Collectors.toCollection(ArrayList::new));
        java.util.Collections.shuffle(families, new Random(7));
        Map<Sample, Double> scores = java.util.Collections.synchronizedMap(new java.util.IdentityHashMap<>());
        double[][] whole = new double[1][];
        IntStream.rangeClosed(0, FOLDS).parallel().forEach(f -> {
            if (f == FOLDS) {
                whole[0] = fit(samples);
                return;
            }
            Predicate<Sample> out0 = s -> families.indexOf(s.family) % FOLDS == f;
            double[] w = fit(samples.stream().filter(out0.negate()).toList());
            samples.stream().filter(out0).forEach(s -> scores.put(s, margin(w, s.features)));
        });
        double[] calm = calibrate(scores);
        scores.replaceAll((s, m) -> sigmoid(calm[0] * m + calm[1]));
        out.append(String.format(Locale.ROOT, "confidence multiplied by %.3f, shifted by %.3f%n", calm[0], calm[1]));
        for (double at : new double[] {0.01, 0.02, 0.05, 0.1, 0.2, 0.5, 0.6, 0.7, 0.75, 0.8, 0.85, 0.9, 0.95}) {
            out.append(String.format(Locale.ROOT, "families left out, at %.2f: library recall %.3f false alarms %.3f | development recall %.3f false alarms %.3f%n", at, rate(scores, s -> s.scam && !s.family.startsWith("dev"), at),
                rate(scores, s -> !s.scam && !s.family.startsWith("dev"), at), rate(scores, s -> s.scam && s.family.startsWith("dev"), at), rate(scores, s -> !s.scam && s.family.startsWith("dev"), at)));
        }
        out.append("left out: ordinary messages that sound like a scam, and scams that sound ordinary\n");
        scores.entrySet().stream().filter(e -> e.getKey().scam ? e.getValue() <= 0.15 : e.getValue() >= 0.8).sorted(Map.Entry.comparingByValue()).map(e -> String.format(Locale.ROOT, "  %.2f %s %s: %s%n", e.getValue(), e.getKey().scam ? "SCAM" : "ok", e.getKey().family, e.getKey().text))
            .forEach(out::append);
        Map<String, List<Double>> byFamily = new TreeMap<>();
        scores.forEach((s, p) -> {
            if (!s.family.startsWith("dev")) byFamily.computeIfAbsent((s.scam ? "scam " : "ok ") + s.family, k -> new ArrayList<>()).add(p);
        });
        byFamily.forEach((k, v) -> out.append(String.format(Locale.ROOT, "%-26s flagged at .8: %.2f%n", k, v.stream().filter(p -> p >= 0.8).count() / (double) v.size())));

        double[] w = whole[0];
        double largest = 0;
        for (int i = 0; i < PatternModel.SIZE; i++) largest = Math.max(largest, Math.abs(w[i]));
        byte[] weights = new byte[PatternModel.SIZE];
        for (int i = 0; i < weights.length; i++) weights[i] = (byte) Math.round(w[i] / largest * 127);
        try (var data = new DataOutputStream(new GZIPOutputStream(Files.newOutputStream(Path.of("target/pattern-model.bin.gz"))))) {
            data.writeFloat((float) (calm[0] * largest / 127));
            data.writeFloat((float) (calm[0] * w[PatternModel.SIZE] + calm[1]));
            data.write(weights);
        }
        Files.writeString(Path.of("target/pattern-model.txt"), out);
        assertThat(samples.size()).isGreaterThan(3000);
    }

    /** Logistic regression by accelerated gradient descent, the two classes weighted alike. The same samples always give the same weights. */
    private static double[] fit(List<Sample> all) {
        double scam = all.stream().filter(Sample::scam).mapToDouble(Sample::weight).sum();
        double ok = all.stream().filter(s -> !s.scam).mapToDouble(Sample::weight).sum();
        // Only what several lines share is learned, packed closely together so that thousands of passes stay quick.
        boolean[] shared = shared(all);
        int[] place = new int[PatternModel.SIZE];
        int size = 0;
        for (int i = 0; i < place.length; i++) place[i] = shared[i] ? size++ : -1;
        int[][] rows = all.stream().map(s -> IntStream.of(s.features).map(i -> place[i]).filter(i -> i >= 0).toArray()).toArray(int[][]::new);
        double[] lengths = all.stream().mapToDouble(s -> Math.sqrt(Math.max(1, s.features.length))).toArray();
        double[] w = new double[size + 1];
        double[] ahead = w.clone();
        double[] slope = new double[w.length];
        double momentum = 1;
        for (int step = 0; step < STEPS; step++) {
            java.util.Arrays.fill(slope, 0);
            for (int r = 0; r < rows.length; r++) {
                Sample s = all.get(r);
                double sum = 0;
                for (int i : rows[r]) sum += ahead[i];
                double error = ((s.scam ? 1 : 0) - sigmoid(ahead[size] + sum / lengths[r])) * s.weight / 2 / (s.scam ? scam : ok);
                for (int i : rows[r]) slope[i] += error / lengths[r];
                slope[size] += error;
            }
            double next = (1 + Math.sqrt(1 + 4 * momentum * momentum)) / 2;
            for (int i = 0; i < w.length; i++) {
                double moved = ahead[i] + 2 * (slope[i] - (i < size ? RESTRAINT * ahead[i] : 0));
                ahead[i] = moved + (momentum - 1) / next * (moved - w[i]);
                w[i] = moved;
            }
            momentum = next;
        }
        double[] out = new double[PatternModel.SIZE + 1];
        for (int i = 0; i < place.length; i++) if (place[i] >= 0) out[i] = w[place[i]];
        out[PatternModel.SIZE] = w[size];
        return out;
    }

    /** What appears in a single line says something about that line, not about scams. */
    private static boolean[] shared(List<Sample> all) {
        String[] seen = new String[PatternModel.SIZE];
        boolean[] out = new boolean[PatternModel.SIZE];
        for (Sample s : all) for (int i : s.features) {
            if (seen[i] == null) seen[i] = s.line;
            else if (!seen[i].equals(s.line)) out[i] = true;
        }
        return out;
    }

    /** Scale and shift that make the confidence honest on families the model was not shown: 0.9 should be right nine times out of ten. */
    private static double[] calibrate(Map<Sample, Double> margins) {
        double scam = margins.keySet().stream().filter(Sample::scam).mapToDouble(Sample::weight).sum();
        double ok = margins.keySet().stream().filter(s -> !s.scam).mapToDouble(Sample::weight).sum();
        double scale = 1;
        double shift = 0;
        for (int step = 0; step < 3000; step++) {
            double a = 0;
            double b = 0;
            for (var e : margins.entrySet()) {
                Sample s = e.getKey();
                double error = ((s.scam ? 1 : 0) - sigmoid(scale * e.getValue() + shift)) * s.weight / 2 / (s.scam ? scam : ok);
                a += error * e.getValue();
                b += error;
            }
            scale += 0.1 * a;
            shift += 0.1 * b;
        }
        return new double[] {scale, shift};
    }

    private static double margin(double[] w, int[] f) {
        double sum = 0;
        for (int i : f) sum += w[i];
        return w[PatternModel.SIZE] + sum / Math.sqrt(Math.max(1, f.length));
    }

    private static double sigmoid(double x) {
        return 1 / (1 + Math.exp(-x));
    }

    private static double rate(Map<Sample, Double> scores, Predicate<Sample> of, double at) {
        var v = scores.entrySet().stream().filter(e -> of.test(e.getKey())).toList();
        return v.stream().filter(e -> e.getValue() >= at).count() / (double) v.size();
    }
}
