package dev.rootlens.rag;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Deterministic local embedding: TF-IDF-weighted feature hashing into a
 * fixed-dimension vector, L2-normalized for cosine similarity. Same text
 * always produces the same vector; no network, no API key.
 *
 * Honest limit: this captures word overlap weighted by rarity, not learned
 * semantics — "oversell" and "double charge" do not become near each other
 * unless they share tokens. It is the offline default, not a replacement
 * for a learned embedding model.
 */
public class LocalEmbeddingModel implements EmbeddingModel {

    private static final int DIMENSIONS = 384;

    private final Map<String, Double> idf;

    /** Builds IDF weights from the corpus being indexed. */
    public LocalEmbeddingModel(List<CodeChunk> corpus) {
        Map<String, Integer> df = new HashMap<>();
        for (CodeChunk chunk : corpus) {
            for (String term : Tokenizer.tokenize(chunk.symbol() + " " + chunk.source())
                    .stream().distinct().toList()) {
                df.merge(term, 1, Integer::sum);
            }
        }
        int n = Math.max(1, corpus.size());
        this.idf = new HashMap<>();
        df.forEach((term, count) ->
                idf.put(term, Math.log(1 + (n - count + 0.5) / (count + 0.5))));
    }

    @Override
    public double[] embed(String text) {
        double[] vector = new double[DIMENSIONS];
        Map<String, Integer> tf = new HashMap<>();
        for (String token : Tokenizer.tokenize(text)) {
            tf.merge(token, 1, Integer::sum);
        }
        tf.forEach((term, count) -> {
            double weight = (1 + Math.log(count)) * idf.getOrDefault(term, 1.0);
            int bucket = Math.floorMod(term.hashCode(), DIMENSIONS);
            // Signed hashing: collisions cancel on average instead of adding up.
            double sign = (term.hashCode() & 1) == 0 ? 1.0 : -1.0;
            vector[bucket] += sign * weight;
        });
        double norm = 0;
        for (double v : vector) {
            norm += v * v;
        }
        norm = Math.sqrt(norm);
        if (norm > 0) {
            for (int i = 0; i < vector.length; i++) {
                vector[i] /= norm;
            }
        }
        return vector;
    }

    @Override
    public int dimensions() {
        return DIMENSIONS;
    }

    @Override
    public String name() {
        return "local-tfidf-hashing-" + DIMENSIONS;
    }
}
