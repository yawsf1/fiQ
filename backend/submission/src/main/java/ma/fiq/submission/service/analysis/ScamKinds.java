package ma.fiq.submission.service.analysis;



import java.io.DataInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import java.util.zip.GZIPInputStream;

/**
 * Says which known scam a message is, whatever its words or its language: every scam of the library is told in Darija, Arabic, French
 * and often English, and this model learned from all of them what they have in common. It reads the same clues as {@link PatternModel},
 * inside this service and for free. Trained by {@code scripts/test.sh kinds}.
 */
public final class ScamKinds {
    /** Surer than this, the name is right more than nine times out of ten; chosen on the development half of reworded.txt. */
    public static final double SURE = 0.5;

    /** @param sure how far this scam stands out from all others, 0 to 1 */
    public record Guess(String family, String category, double sure) {}

    private final String[] families;
    private final String[] categories;
    private final int[] features;
    private final byte[] weights;
    private final float[] bias;
    private final float scale;

    public ScamKinds(String[] families, String[] categories, int[] features, byte[] weights, float[] bias, float scale) {
        this.families = families;
        this.categories = categories;
        this.features = features;
        this.weights = weights;
        this.bias = bias;
        this.scale = scale;
    }

    public static ScamKinds load() {
        try (var in = new DataInputStream(new java.io.BufferedInputStream(new GZIPInputStream(ScamKinds.class.getResourceAsStream("/scam-kinds.bin.gz"))))) {
            int kinds = in.readInt();
            int size = in.readInt();
            float scale = in.readFloat();
            String[] families = new String[kinds];
            String[] categories = new String[kinds];
            float[] bias = new float[kinds];
            for (int k = 0; k < kinds; k++) {
                families[k] = in.readUTF();
                categories[k] = in.readUTF();
                bias[k] = in.readFloat();
            }
            int[] features = new int[size];
            for (int i = 0; i < size; i++) features[i] = in.readInt();
            byte[] weights = in.readNBytes(size * kinds);
            if (weights.length != size * kinds) throw new IOException("truncated model");
            return new ScamKinds(families, categories, features, weights, bias, scale);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The scams this most resembles, however unsure, best first. It does not say whether the message is a scam: ask only about suspicious ones. */
    public List<Guess> likely(String raw, int n) {
        int[] found = PatternModel.features(raw);
        double[] sum = new double[families.length];
        for (int f : found) {
            int at = Arrays.binarySearch(features, f);
            if (at >= 0) for (int k = 0; k < sum.length; k++) sum[k] += weights[at * sum.length + k];
        }
        double total = 0;
        for (int k = 0; k < sum.length; k++) {
            sum[k] = Math.exp(bias[k] + scale * sum[k] / Math.sqrt(Math.max(1, found.length)));
            total += sum[k];
        }
        double all = total;
        return IntStream.range(0, sum.length).boxed().sorted(Comparator.comparingDouble(k -> -sum[k])).limit(n).map(k -> new Guess(families[k], categories[k], sum[k] / all)).toList();
    }

    public Guess closest(String raw) {
        return likely(raw, 1).getFirst();
    }

    public String category(String family) {
        return categories[List.of(families).indexOf(family)];
    }

    /** The name of the scam, only when fiQ is sure enough to say it to someone. */
    public Optional<Guess> of(String raw) {
        return Optional.of(closest(raw)).filter(g -> g.sure() >= SURE);
    }
}
