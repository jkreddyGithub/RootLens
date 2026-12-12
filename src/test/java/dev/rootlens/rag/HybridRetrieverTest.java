package dev.rootlens.rag;

import dev.rootlens.rag.HybridRetriever.Mode;
import dev.rootlens.rag.HybridRetriever.Passage;
import dev.rootlens.rag.HybridRetriever.Result;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Step 3 verification: hybrid fusion keeps each defect method at the top
 * with citations, the BM25 fallback engages and reports itself when the
 * vector store is empty, and local embeddings are deterministic.
 */
class HybridRetrieverTest {

    private static final Path SOURCE_ROOT = Path.of("src/main/java");

    private record Fixture(List<CodeChunk> chunks, Bm25Index bm25,
                           LocalEmbeddingModel embeddings, LocalVectorStore store) {
    }

    private Fixture fixture() {
        List<CodeChunk> chunks = new JavaMethodChunker().chunkTree(SOURCE_ROOT);
        Bm25Index bm25 = new Bm25Index(chunks);
        LocalEmbeddingModel embeddings = new LocalEmbeddingModel(chunks);
        LocalVectorStore store = new LocalVectorStore();
        for (CodeChunk chunk : chunks) {
            store.upsert(chunk, embeddings.embed(chunk.symbol() + " " + chunk.source()));
        }
        return new Fixture(chunks, bm25, embeddings, store);
    }

    @Test
    void hybridRanksEachDefectMethodFirstWithCitation() {
        Fixture f = fixture();
        HybridRetriever retriever = new HybridRetriever(f.bm25(), f.embeddings(), f.store());

        assertFirst(retriever, "coupon discount larger than ten percent of subtotal shipping",
                "PricingService.applyCoupon");
        assertFirst(retriever, "inventory reserve stock never decrements oversell available units",
                "InventoryService.reserve");
        assertFirst(retriever, "payment retry idempotency key double charge timeout capture",
                "PaymentService.chargeWithRetry");
    }

    @Test
    void fallbackEngagesWhenVectorStoreEmpty() {
        Fixture f = fixture();
        HybridRetriever retriever =
                new HybridRetriever(f.bm25(), f.embeddings(), new LocalVectorStore());

        Result result = retriever.retrieve("coupon discount shipping subtotal");
        assertEquals(Mode.BM25_FALLBACK, result.mode());
        assertEquals("PricingService.applyCoupon", result.passages().get(0).chunk().symbol());
    }

    @Test
    void embeddingsAreDeterministicAndSelfSimilar() {
        Fixture f = fixture();
        double[] a = f.embeddings().embed("coupon discount shipping");
        double[] b = f.embeddings().embed("coupon discount shipping");
        assertTrue(Arrays.equals(a, b));
        assertEquals(1.0, LocalVectorStore.cosine(a, a), 1e-9);
        assertEquals(384, f.embeddings().dimensions());
    }

    private void assertFirst(HybridRetriever retriever, String query, String expectedSymbol) {
        Result result = retriever.retrieve(query);
        assertEquals(Mode.HYBRID, result.mode());
        List<String> symbols = result.passages().stream()
                .map(p -> p.chunk().symbol()).toList();
        System.out.println("hybrid: " + query + " -> " + symbols);
        Passage top = result.passages().get(0);
        assertEquals(expectedSymbol, top.chunk().symbol(), symbols.toString());
        assertTrue(top.citation().contains(".java:"), top.citation());
        assertTrue(result.passages().size() <= 4);
    }
}
