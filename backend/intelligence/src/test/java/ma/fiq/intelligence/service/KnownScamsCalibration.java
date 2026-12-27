package ma.fiq.intelligence.service;



import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import ma.fiq.common.text.Indicators;
import ma.fiq.common.text.ScamLibrary;
import org.junit.jupiter.api.Test;

/** How close messages come to the library, to choose the thresholds in KnownScams and RiskEngine. A measurement, started by {@code scripts/test.sh library}. */
class KnownScamsCalibration {
    @Test
    void measure() throws Exception {
        var e = new Embeddings.Local();
        List<float[]> library = ScamLibrary.scams(KnownScams.VARIANTS).parallelStream().map(s -> e.embed(Indicators.redact(s.text()))).toList();
        var out = new StringBuilder("library " + library.size() + "\n");
        report(out, "ordinary", ScamLibrary.ordinary(3).stream().map(ScamLibrary.Entry::text).toList(), library, e);
        for (String set : List.of("DEV")) for (String label : List.of("LEGIT", "SCAM"))
            report(out, set + " " + label, Files.readAllLines(Path.of("../submission/src/test/resources/ai-evaluation.txt")).stream().map(l -> l.split("\\|", 5)).filter(p -> p.length == 5 && p[0].equals(set) && p[2].equals(label)).map(p -> p[4]).toList(), library, e);
        Files.writeString(Path.of("target/library.txt"), out);
    }

    private record Near(double similarity, String text) {}

    private static void report(StringBuilder out, String name, List<String> texts, List<float[]> library, Embeddings e) {
        List<Near> near = new ArrayList<>(texts.parallelStream().map(t -> {
            float[] v = e.embed(Indicators.redact(t));
            double best = 0;
            for (float[] l : library) {
                double dot = 0;
                for (int i = 0; i < l.length; i++) dot += l[i] * v[i];
                best = Math.max(best, dot);
            }
            return new Near(best, t);
        }).toList());
        near.sort(Collections.reverseOrder(java.util.Comparator.comparingDouble(Near::similarity)));
        out.append(name).append(" n=").append(near.size());
        for (double at : new double[] {0.65, 0.7, 0.74, 0.77, 0.8, 0.83, 0.86}) out.append(String.format(Locale.ROOT, " | %.2f: %.3f", at, near.stream().filter(x -> x.similarity >= at).count() / (double) near.size()));
        out.append('\n');
        if (!name.contains("SCAM")) near.stream().limit(10).forEach(x -> out.append(String.format(Locale.ROOT, "   %.3f %s%n", x.similarity, x.text)));
    }
}
