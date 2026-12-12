package dev.rootlens.rag;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Owns the index lifecycle: chunk the source tree, build BM25, embed every
 * chunk into the vector store. Reindexing is manual (POST /api/rag/reindex)
 * with no freshness SLA, as in the submission — the status endpoint reports
 * chunk count, store, embedding model, and last index time so staleness is
 * visible instead of hidden.
 */
@Service
public class RagIndexService {

    public record Status(int chunkCount, String vectorStore, String embeddingModel,
                         boolean vectorAvailable, long lastIndexedEpochMs) {
    }

    private record IndexState(List<CodeChunk> chunks, Bm25Index bm25,
                              EmbeddingModel embeddingModel, VectorStore vectorStore,
                              long indexedAtEpochMs) {
    }

    private final JavaMethodChunker chunker;
    private final Path sourceRoot;
    private final AtomicReference<IndexState> state = new AtomicReference<>();

    public RagIndexService(JavaMethodChunker chunker,
                           @Value("${rootlens.source-root:src/main/java}") String sourceRoot) {
        this.chunker = chunker;
        this.sourceRoot = Path.of(sourceRoot);
    }

    public synchronized Status reindex() {
        List<CodeChunk> chunks = chunker.chunkTree(sourceRoot);
        Bm25Index bm25 = new Bm25Index(chunks);
        LocalEmbeddingModel embeddingModel = new LocalEmbeddingModel(chunks);
        LocalVectorStore vectorStore = new LocalVectorStore();
        for (CodeChunk chunk : chunks) {
            vectorStore.upsert(chunk, embeddingModel.embed(chunk.symbol() + " " + chunk.symbol() + " " + chunk.symbol() + " " + chunk.source()));
        }
        state.set(new IndexState(chunks, bm25, embeddingModel, vectorStore,
                System.currentTimeMillis()));
        return status();
    }

    public Status status() {
        IndexState current = state.get();
        if (current == null) {
            return new Status(0, "none", "none", false, 0);
        }
        return new Status(current.chunks().size(), current.vectorStore().name(),
                current.embeddingModel().name(), current.vectorStore().available(),
                current.indexedAtEpochMs());
    }

    public List<CodeChunk> chunks() {
        IndexState current = state.get();
        return current == null ? List.of() : current.chunks();
    }

    /** Embedding vector for one indexed chunk, for the /visual inspector. */
    public double[] embeddingFor(CodeChunk chunk) {
        IndexState current = state.get();
        if (current == null) {
            reindex();
            current = state.get();
        }
        return current.embeddingModel().embed(chunk.symbol() + " " + chunk.symbol() + " " + chunk.symbol() + " " + chunk.source());
    }

    public HybridRetriever.Result retrieve(String query, int maxPassages) {
        IndexState current = state.get();
        if (current == null) {
            reindex();
            current = state.get();
        }
        return new HybridRetriever(current.bm25(), current.embeddingModel(),
                current.vectorStore()).retrieve(query, maxPassages);
    }
}
