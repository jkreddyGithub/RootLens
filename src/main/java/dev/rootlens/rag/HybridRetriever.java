package dev.rootlens.rag;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Hybrid retrieval as specced in the submission: BM25 and cosine each
 * contribute up to 30 candidates, scores are min-max normalized per list,
 * then fused 45% BM25 / 55% cosine. Up to 4 cited passages are returned.
 *
 * When the vector store is unavailable or empty, retrieval falls back to
 * BM25-only and says so in the result mode — degraded, never silent.
 *
 * The 45/55 weights come from the submission; Step 5's ablation measures
 * BM25-only versus hybrid on the gold cases instead of trusting them.
 */
public class HybridRetriever {

    public enum Mode {HYBRID, BM25_FALLBACK}

    public record Passage(CodeChunk chunk, double fusedScore,
                          double bm25Score, double cosineScore, double rerankScore) {
        public String citation() {
            return chunk.citation();
        }
    }

    public record Result(Mode mode, List<Passage> passages) {
    }

    static final int CANDIDATES = 30;
    static final int RERANK_POOL = 10;
    static final int MAX_PASSAGES = 4;
    static final double BM25_WEIGHT = 0.45;
    static final double COSINE_WEIGHT = 0.55;

    private final Bm25Index bm25;
    private final EmbeddingModel embeddingModel;
    private final VectorStore vectorStore;

    public HybridRetriever(Bm25Index bm25, EmbeddingModel embeddingModel,
                           VectorStore vectorStore) {
        this.bm25 = bm25;
        this.embeddingModel = embeddingModel;
        this.vectorStore = vectorStore;
    }

    public Result retrieve(String query) {
        return retrieve(query, MAX_PASSAGES);
    }

    public Result retrieve(String query, int maxPassages) {
        return retrieve(query, maxPassages, true);
    }

    /** rerank=false exposes fusion-only ranking for the Step 5 ablation. */
    public Result retrieve(String query, int maxPassages, boolean rerank) {
        List<Bm25Index.ScoredChunk> lexical = bm25.search(query, CANDIDATES);

        if (!vectorStore.available() || vectorStore.size() == 0) {
            List<Passage> passages = lexical.stream()
                    .limit(maxPassages)
                    .map(s -> new Passage(s.chunk(), s.score(), s.score(), 0, s.score()))
                    .toList();
            return new Result(Mode.BM25_FALLBACK, passages);
        }

        List<VectorStore.ScoredChunk> semantic =
                vectorStore.search(embeddingModel.embed(query), CANDIDATES);

        Map<String, Double> bm25Norm = normalize(
                lexical.stream().collect(HashMap::new,
                        (m, s) -> m.put(s.chunk().id(), s.score()), HashMap::putAll));
        Map<String, Double> cosineNorm = normalize(
                semantic.stream().collect(HashMap::new,
                        (m, s) -> m.put(s.chunk().id(), s.cosine()), HashMap::putAll));

        Map<String, CodeChunk> byId = new HashMap<>();
        lexical.forEach(s -> byId.put(s.chunk().id(), s.chunk()));
        semantic.forEach(s -> byId.put(s.chunk().id(), s.chunk()));

        List<Passage> fused = byId.values().stream()
                .map(chunk -> {
                    double b = bm25Norm.getOrDefault(chunk.id(), 0.0);
                    double c = cosineNorm.getOrDefault(chunk.id(), 0.0);
                    double f = BM25_WEIGHT * b + COSINE_WEIGHT * c;
                    return new Passage(chunk, f, b, c, f);
                })
                .sorted(Comparator.comparingDouble(Passage::fusedScore).reversed())
                .limit(RERANK_POOL)
                .toList();
        if (!rerank) {
            return new Result(Mode.HYBRID, fused.stream().limit(maxPassages).toList());
        }
        return new Result(Mode.HYBRID, rerank(query, fused, maxPassages));
    }

    /**
     * Deterministic reranking stage (the submission had none — review
     * weakness #2; designed in DocLens, built here). Fusion scores reward
     * term density in short chunks, which can put a helper method above the
     * method that owns the behavior. The reranker adds two signals fusion
     * cannot see: query-term coverage (how much of the symptom this chunk
     * accounts for) and symbol match (query terms in the method name).
     */
    private List<Passage> rerank(String query, List<Passage> pool, int maxPassages) {
        java.util.Set<String> queryTerms = new java.util.HashSet<>(Tokenizer.tokenize(query));
        if (queryTerms.isEmpty()) {
            return pool.stream().limit(maxPassages).toList();
        }
        return pool.stream()
                .map(p -> {
                    java.util.Set<String> chunkTerms = new java.util.HashSet<>(
                            Tokenizer.tokenize(p.chunk().symbol() + " " + p.chunk().source()));
                    long covered = queryTerms.stream().filter(chunkTerms::contains).count();
                    double coverage = (double) covered / queryTerms.size();
                    java.util.Set<String> symbolTerms = new java.util.HashSet<>(
                            Tokenizer.tokenize(p.chunk().symbol()));
                    long symbolMatches = queryTerms.stream().filter(symbolTerms::contains).count();
                    double symbolScore = (double) symbolMatches / queryTerms.size();
                    double rerank = p.fusedScore() + 0.25 * coverage + 0.15 * symbolScore;
                    return new Passage(p.chunk(), p.fusedScore(), p.bm25Score(),
                            p.cosineScore(), rerank);
                })
                .sorted(Comparator.comparingDouble(Passage::rerankScore).reversed())
                .limit(maxPassages)
                .toList();
    }

    /** Min-max normalization to [0, 1]; a single distinct score maps to 1. */
    private Map<String, Double> normalize(Map<String, Double> scores) {
        if (scores.isEmpty()) {
            return scores;
        }
        double min = scores.values().stream().mapToDouble(Double::doubleValue).min().orElse(0);
        double max = scores.values().stream().mapToDouble(Double::doubleValue).max().orElse(0);
        Map<String, Double> normalized = new HashMap<>();
        scores.forEach((id, score) ->
                normalized.put(id, max == min ? 1.0 : (score - min) / (max - min)));
        return normalized;
    }
}
