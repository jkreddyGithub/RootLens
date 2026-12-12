package dev.rootlens.rag;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Local Okapi BM25 lexical index over code chunks: k1 = 1.5, b = 0.75,
 * Lucene-style non-negative IDF. This is the keyword half of RootLens
 * hybrid retrieval and the fallback when semantic search is unavailable.
 */
public class Bm25Index {

    public record ScoredChunk(CodeChunk chunk, double score) {
    }

    private static final double K1 = 1.5;
    private static final double B = 0.75;

    private final List<CodeChunk> chunks;
    private final List<Map<String, Integer>> termFrequencies;
    private final Map<String, Integer> documentFrequency;
    private final double averageLength;

    public Bm25Index(List<CodeChunk> chunks) {
        this.chunks = List.copyOf(chunks);
        this.termFrequencies = new ArrayList<>();
        this.documentFrequency = new HashMap<>();
        long totalLength = 0;
        for (CodeChunk chunk : chunks) {
            // Symbol field weighted x3 (fielded search): a query term matching
            // the method name is stronger evidence than one in the body.
            String symbol = chunk.symbol();
            List<String> tokens = Tokenizer.tokenize(
                    symbol + " " + symbol + " " + symbol + " " + chunk.source());
            Map<String, Integer> tf = new HashMap<>();
            for (String token : tokens) {
                tf.merge(token, 1, Integer::sum);
            }
            termFrequencies.add(tf);
            totalLength += tokens.size();
            for (String term : tf.keySet()) {
                documentFrequency.merge(term, 1, Integer::sum);
            }
        }
        this.averageLength = chunks.isEmpty() ? 0 : (double) totalLength / chunks.size();
    }

    public int size() {
        return chunks.size();
    }

    /** Ranked chunks with score > 0, best first, at most topK. */
    public List<ScoredChunk> search(String query, int topK) {
        List<String> queryTerms = Tokenizer.tokenize(query);
        List<ScoredChunk> scored = new ArrayList<>();
        int n = chunks.size();
        for (int i = 0; i < n; i++) {
            Map<String, Integer> tf = termFrequencies.get(i);
            int docLength = tf.values().stream().mapToInt(Integer::intValue).sum();
            double score = 0;
            for (String term : queryTerms) {
                int freq = tf.getOrDefault(term, 0);
                if (freq == 0) {
                    continue;
                }
                int df = documentFrequency.getOrDefault(term, 0);
                double idf = Math.log(1 + (n - df + 0.5) / (df + 0.5));
                double norm = freq * (K1 + 1)
                        / (freq + K1 * (1 - B + B * docLength / averageLength));
                score += idf * norm;
            }
            if (score > 0) {
                scored.add(new ScoredChunk(chunks.get(i), score));
            }
        }
        scored.sort(Comparator.comparingDouble(ScoredChunk::score).reversed());
        return scored.subList(0, Math.min(topK, scored.size()));
    }
}
