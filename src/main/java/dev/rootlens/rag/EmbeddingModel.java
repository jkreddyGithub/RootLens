package dev.rootlens.rag;

/**
 * Turns text into a vector for semantic search. The submission used
 * Pinecone's integrated embedding (llama-text-embed-v2, 1,024-dim); the
 * local implementation is a deterministic TF-IDF hashing embedding so the
 * system runs offline with no API key. The interface is the seam where a
 * learned embedding model plugs in.
 */
public interface EmbeddingModel {

    double[] embed(String text);

    int dimensions();

    String name();
}
