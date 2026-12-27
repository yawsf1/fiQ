package ma.fiq.submission.service.analysis;



import static org.assertj.core.api.Assertions.assertThat;

import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.IntStream;
import java.util.zip.GZIPOutputStream;
import ma.fiq.common.text.ScamLibrary;
import org.junit.jupiter.api.Test;

/**
 * Teaches {@link ScamKinds} from the library and measures it on reworded.txt, which it never learns from. Not named *Test on purpose:
 * started by {@code scripts/test.sh kinds}.
 */
class ScamKindsTraining {
    private static final int VARIANTS = 10;
    private static final int STEPS = 110;
    /** Clues that move no scam by more than this, of 127, are left out of the file. */
    private static final int FAINT = 4;
    private static final double RESTRAINT = 1e-6;

    private record Sample(int kind, int[] features, double weight) {}

    private record Told(String set, String family, String language, String text) {}

    @Test
    void train() throws IOException {
        Map<String, String> categories = new LinkedHashMap<>();
        ScamLibrary.scams(1).forEach(e -> categories.put(e.family(), e.category()));
        List<String> kinds = List.copyOf(categories.keySet());
        List<Sample> samples = new ArrayList<>();
        var entries = ScamLibrary.scams(VARIANTS);
        Map<String, Integer> size = new TreeMap<>();
        entries.forEach(e -> size.merge(e.family(), 1, Integer::sum));
        samples.addAll(entries.parallelStream().map(e -> new Sample(kinds.indexOf(e.family()), PatternModel.features(e.text()), 1.0 / size.get(e.family()))).toList());
        ScamKinds model = fit(samples, kinds, categories);

        var out = new StringBuilder();
        List<Told> told = new String(getClass().getResourceAsStream("/reworded.txt").readAllBytes(), StandardCharsets.UTF_8).lines().filter(l -> !l.startsWith("#")).map(l -> l.split("\\|", 4)).map(p -> new Told(p[0], p[1], p[2], p[3])).toList();
        for (String set : List.of("DEV", "TEST")) {
            for (double at : new double[] {0, 0.2, 0.3, 0.4, 0.5, 0.6, 0.7, 0.8}) {
                int right = 0;
                int wrong = 0;
                for (Told t : told) if (t.set.equals(set)) {
                    var g = model.closest(t.text);
                    if (g.sure() < at) continue;
                    if (g.family().equals(t.family)) right++;
                    else wrong++;
                }
                out.append(String.format(Locale.ROOT, "%s at %.1f: named rightly %d, wrongly %d, of %d%n", set, at, right, wrong, told.stream().filter(t -> t.set.equals(set)).count()));
            }
        }
        for (Told t : told) if (t.set.equals("DEV")) {
            var g = model.closest(t.text);
            if (!g.family().equals(t.family)) out.append(String.format(Locale.ROOT, "  %s %s -> %s %.2f%n", t.family, t.language, g.family(), g.sure()));
        }
        Files.writeString(Path.of("target/scam-kinds.txt"), out);
        assertThat(kinds).hasSizeGreaterThan(80);
    }

    private static ScamKinds fit(List<Sample> samples, List<String> kinds, Map<String, String> categories) throws IOException {
        int k = kinds.size();
        int[] used = samples.stream().flatMapToInt(s -> Arrays.stream(s.features)).distinct().sorted().toArray();
        int[][] rows = samples.stream().map(s -> Arrays.stream(s.features).map(f -> Arrays.binarySearch(used, f)).toArray()).toArray(int[][]::new);
        float[] w = new float[(used.length + 1) * k];
        float[] ahead = w.clone();
        double total = samples.stream().mapToDouble(Sample::weight).sum();
        int threads = 4;
        double momentum = 1;
        float[][] slopes = new float[threads][w.length];
        for (int step = 0; step < STEPS; step++) {
            float[] at = ahead;
            IntStream.range(0, threads).parallel().forEach(t -> {
                float[] slope = slopes[t];
                Arrays.fill(slope, 0);
                double[] p = new double[k];
                for (int r = t; r < rows.length; r += threads) {
                    Sample s = samples.get(r);
                    float length = (float) (1 / Math.sqrt(Math.max(1, s.features.length)));
                    for (int c = 0; c < k; c++) p[c] = at[used.length * k + c];
                    for (int f : rows[r]) for (int c = 0; c < k; c++) p[c] += at[f * k + c] * length;
                    double max = Arrays.stream(p).max().orElse(0);
                    double sum = 0;
                    for (int c = 0; c < k; c++) sum += p[c] = Math.exp(p[c] - max);
                    for (int c = 0; c < k; c++) p[c] = ((c == s.kind ? 1 : 0) - p[c] / sum) * s.weight / total;
                    for (int f : rows[r]) for (int c = 0; c < k; c++) slope[f * k + c] += (float) (p[c] * length);
                    for (int c = 0; c < k; c++) slope[used.length * k + c] += (float) p[c];
                }
            });
            double next = (1 + Math.sqrt(1 + 4 * momentum * momentum)) / 2;
            float keep = (float) ((momentum - 1) / next);
            IntStream.range(0, threads).parallel().forEach(t -> {
                for (int i = t * (w.length / threads); i < (t == threads - 1 ? w.length : (t + 1) * (w.length / threads)); i++) {
                    float g = slopes[0][i] + slopes[1][i] + slopes[2][i] + slopes[3][i];
                    float moved = ahead[i] + 2 * k / 4f * (g - (float) RESTRAINT * ahead[i]);
                    ahead[i] = moved + keep * (moved - w[i]);
                    w[i] = moved;
                }
            });
            momentum = next;
        }
        float largest = 0;
        for (int i = 0; i < used.length * k; i++) largest = Math.max(largest, Math.abs(w[i]));
        float unit = largest / 127;
        int[] kept = IntStream.range(0, used.length).filter(f -> IntStream.range(0, k).anyMatch(c -> Math.abs(w[f * k + c]) > FAINT * unit)).toArray();
        byte[] weights = new byte[kept.length * k];
        for (int i = 0; i < kept.length; i++) for (int c = 0; c < k; c++) weights[i * k + c] = (byte) Math.round(w[kept[i] * k + c] / unit);
        int[] clues = Arrays.stream(kept).map(i -> used[i]).toArray();
        float[] bias = Arrays.copyOfRange(w, used.length * k, w.length);
        try (var data = new DataOutputStream(new java.io.BufferedOutputStream(new GZIPOutputStream(Files.newOutputStream(Path.of("target/scam-kinds.bin.gz")))))) {
            data.writeInt(k);
            data.writeInt(clues.length);
            data.writeFloat(unit);
            for (int c = 0; c < k; c++) {
                data.writeUTF(kinds.get(c));
                data.writeUTF(categories.get(kinds.get(c)));
                data.writeFloat(bias[c]);
            }
            for (int f : clues) data.writeInt(f);
            data.write(weights);
        }
        return new ScamKinds(kinds.toArray(String[]::new), kinds.stream().map(categories::get).toArray(String[]::new), clues, weights, bias, unit);
    }
}
