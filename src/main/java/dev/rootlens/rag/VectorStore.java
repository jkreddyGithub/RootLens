package dev.rootlens.rag;

import java.util.List;

/**
 * Semantic search over chunk embeddings. Local in-memory store is the
 * working default; the Pinecone adapter activates when PINECONE_API_KEY
 * and PINECONE_INDEX_HOST are set (namespace rootlens-dev, as in the
 * submission).
 */
public interface VectorStore {

    record ScoredChunk(CodeChunk chunk, double cosine) {
    }

    void upsert(CodeChunk chunk, double[] vector);

    /** Ranked by cosine similarity, best first, at most topK. */
    List<ScoredChunk> search(double[] queryVector, int topK);

    int size();

    String name();

    boolean available();
}
