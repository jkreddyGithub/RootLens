package dev.rootlens.rag;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** In-memory cosine-similarity vector store. Resets on restart. */
public class LocalVectorStore implements VectorStore {

    private record Entry(CodeChunk chunk, double[] vector) {
    }

    private final Map<String, Entry> entries = new ConcurrentHashMap<>();

    @Override
    public void upsert(CodeChunk chunk, double[] vector) {
        entries.put(chunk.id(), new Entry(chunk, vector));
    }

    @Override
    public List<ScoredChunk> search(double[] queryVector, int topK) {
        List<ScoredChunk> scored = new ArrayList<>();
        for (Entry entry : entries.values()) {
            double cosine = cosine(queryVector, entry.vector());
            if (cosine > 0) {
                scored.add(new ScoredChunk(entry.chunk(), cosine));
            }
        }
        scored.sort(Comparator.comparingDouble(ScoredChunk::cosine).reversed());
        return scored.subList(0, Math.min(topK, scored.size()));
    }

    @Override
    public int size() {
        return entries.size();
    }

    @Override
    public String name() {
        return "local-in-memory";
    }

    @Override
    public boolean available() {
        return true;
    }

    static double cosine(double[] a, double[] b) {
        double dot = 0;
        double normA = 0;
        double normB = 0;
        for (int i = 0; i < Math.min(a.length, b.length); i++) {
            dot += a[i] * b[i];
            normA += a[i] * a[i];
            normB += b[i] * b[i];
        }
        if (normA == 0 || normB == 0) {
            return 0;
        }
        return dot / (Math.sqrt(normA) * Math.sqrt(normB));
    }
}
