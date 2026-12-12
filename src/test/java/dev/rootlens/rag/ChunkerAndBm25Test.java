package dev.rootlens.rag;

import dev.rootlens.rag.Bm25Index.ScoredChunk;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Step 2 verification: the chunker finds the three seeded-defect methods
 * with exact citations, and BM25 alone already ranks each defect's method
 * in the top 3 for a plain-words description of the symptom. These queries
 * become the gold cases for the Step 5 evaluation.
 */
class ChunkerAndBm25Test {

    private static final Path SOURCE_ROOT = Path.of("src/main/java");

    private List<CodeChunk> chunks() {
        return new JavaMethodChunker().chunkTree(SOURCE_ROOT);
    }

    @Test
    void chunkerFindsSeededDefectMethodsWithCitations() {
        List<CodeChunk> chunks = chunks();
        List<String> symbols = chunks.stream().map(CodeChunk::symbol).toList();

        assertTrue(symbols.contains("PricingService.applyCoupon"), symbols.toString());
        assertTrue(symbols.contains("InventoryService.reserve"), symbols.toString());
        assertTrue(symbols.contains("PaymentService.chargeWithRetry"), symbols.toString());

        CodeChunk coupon = chunks.stream()
                .filter(c -> c.symbol().equals("PricingService.applyCoupon"))
                .findFirst().orElseThrow();
        assertTrue(coupon.path().endsWith("PricingService.java"));
        assertTrue(coupon.startLine() < coupon.endLine());
        assertTrue(coupon.source().contains("SHIPPING_ESTIMATE_CENTS"));
        System.out.println("chunks indexed: " + chunks.size());
        System.out.println("coupon citation: " + coupon.citation());
    }

    @Test
    void bm25RanksCouponDefectInTopThree() {
        assertTopThree("coupon discount larger than ten percent of subtotal shipping",
                "PricingService.applyCoupon");
    }

    @Test
    void bm25RanksInventoryDefectInTopThree() {
        assertTopThree("inventory reserve stock never decrements oversell available units",
                "InventoryService.reserve");
    }

    @Test
    void bm25RanksPaymentDefectInTopThree() {
        assertTopThree("payment retry idempotency key double charge timeout capture",
                "PaymentService.chargeWithRetry");
    }

    @Test
    void bm25ReturnsNothingForUnrelatedQuery() {
        Bm25Index index = new Bm25Index(chunks());
        assertEquals(List.of(), index.search("capital of France geography", 4));
    }

    private void assertTopThree(String query, String expectedSymbol) {
        Bm25Index index = new Bm25Index(chunks());
        List<ScoredChunk> results = index.search(query, 3);
        List<String> symbols = results.stream().map(r -> r.chunk().symbol()).toList();
        System.out.println(query + " -> " + symbols);
        assertTrue(symbols.contains(expectedSymbol),
                "expected " + expectedSymbol + " in top 3, got " + symbols);
    }
}
