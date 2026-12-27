package ma.fiq.intelligence.service;



import java.util.List;
import java.util.Map;
import ma.fiq.common.text.Lexicon;
import ma.fiq.common.text.Lexicon.Concept;
import ma.fiq.common.text.TextNormalizer;

/** Turns text into vectors. Vectors are only compared with others produced by the same {@link #model()}. */
public interface Embeddings {
    int DIMENSIONS = 384;

    String model();

    float[] embed(String text);

    static String literal(float[] v) {
        StringBuilder s = new StringBuilder(v.length * 9).append('[');
        for (int i = 0; i < v.length; i++) s.append(i == 0 ? "" : ",").append(v[i]);
        return s.append(']').toString();
    }

    /**
     * Built-in, offline and deterministic: 40% fraud concepts (language independent) and 60% hashed trigrams of the
     * script-independent skeleton. It recognises variants of a template well; it is not a general semantic model.
     */
    class Local implements Embeddings {
        private static final int CONCEPTS = 32;
        private static final double CONCEPT_WEIGHT = Math.sqrt(0.4);
        private static final double LEXICAL_WEIGHT = Math.sqrt(0.6);

        @Override
        public String model() {
            return "fiq-local-1";
        }

        @Override
        public float[] embed(String text) {
            double[] v = new double[DIMENSIONS];
            Map<Concept, String> concepts = Lexicon.find(TextNormalizer.normalize(text));
            concepts.keySet().forEach(c -> v[c.ordinal()] = 1);
            scale(v, 0, CONCEPTS, CONCEPT_WEIGHT);
            String s = " " + TextNormalizer.skeleton(text) + " ";
            for (int i = 0; i + 3 <= s.length(); i++) {
                int h = s.substring(i, i + 3).hashCode() * 0x9E3779B9;
                v[CONCEPTS + Math.floorMod(h >>> 8, DIMENSIONS - CONCEPTS)] += 1;
            }
            for (int i = CONCEPTS; i < DIMENSIONS; i++) v[i] = Math.sqrt(v[i]); // frequent trigrams should not dominate
            scale(v, CONCEPTS, DIMENSIONS, LEXICAL_WEIGHT);
            float[] out = new float[DIMENSIONS];
            for (int i = 0; i < DIMENSIONS; i++) out[i] = (float) v[i];
            if (concepts.isEmpty() && s.isBlank()) out[DIMENSIONS - 1] = 1e-3f; // cosine distance needs a non-zero vector
            return out;
        }

        private static void scale(double[] v, int from, int to, double weight) {
            double norm = 0;
            for (int i = from; i < to; i++) norm += v[i] * v[i];
            if (norm == 0) return;
            double f = weight / Math.sqrt(norm);
            for (int i = from; i < to; i++) v[i] *= f;
        }
    }

    /** Any OpenAI-compatible embeddings endpoint that supports the {@code dimensions} parameter. */
    class Remote implements Embeddings {
        record Request(String model, String input, int dimensions) {}
        record Item(float[] embedding) {}
        record Response(List<Item> data) {}

        private final ma.fiq.common.client.ServiceClient client;
        private final String key;
        private final String model;

        public Remote(ma.fiq.common.client.ServiceClient client, String key, String model) {
            this.client = client;
            this.key = key;
            this.model = model;
        }

        @Override
        public String model() {
            return model;
        }

        @Override
        public float[] embed(String text) {
            Response r = client.call(c -> c.post().uri("/embeddings").headers(h -> h.setBearerAuth(key)).body(new Request(model, text, DIMENSIONS)).retrieve().body(Response.class));
            if (r == null || r.data() == null || r.data().isEmpty() || r.data().getFirst().embedding().length != DIMENSIONS) throw new IllegalStateException("Unexpected embedding shape");
            return r.data().getFirst().embedding();
        }
    }
}
