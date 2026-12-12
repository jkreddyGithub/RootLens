# RootLens — Hybrid RAG Root Cause Analysis for a Spring Boot Shopping Application

RootLens correlates observed runtime telemetry with retrieved source code to
answer one question: **which method most likely caused this defect?** A
developer describes the symptom in plain words (or picks a seeded bug, or
opens a real order), and RootLens returns the top candidate methods with
exact file/line citations and a deterministic explanation that traces every
claim to a retrieved passage or an observed event.

Built Dec 11, 2026 from the RootLens project submission (Oct 17, 2026),
implementing its spec and fixing the weaknesses found in review: a
deterministic reranking stage, an access check on developer actions,
measured latency, and an ablation so each retrieval stage has to earn its
place.

## How it works

1. **Shopping app** (`dev.rootlens.shop`) — storefront domain (catalog,
   cart, coupon, checkout, simulated payment, inventory reservation) with
   three seeded defects and an in-memory event sequence per order:
   - *Coupon:* `PricingService.applyCoupon` applies the percentage to
     subtotal **plus a shipping estimate** checkout never adds.
   - *Payment:* `PaymentService.chargeWithRetry` retries after a
     timeout-after-capture with a **fresh idempotency key** → double charge.
   - *Inventory:* `InventoryService.reserve` validates stock but **never
     decrements** it → the same units sell again and again.
2. **Chunking** (`JavaMethodChunker`) — method-level chunks with file,
   symbol (`ClassName.method`), and line-range citations. Signature pattern
   plus brace matching; a method's Javadoc is included so retrieval sees
   documented intent. Regex chunking is fragile versus a Java parser —
   named limit, deterministic for this codebase.
3. **Hybrid retrieval** (`HybridRetriever`) — BM25 (Okapi, k1=1.5, b=0.75,
   Lucene-style IDF, symbol field weighted ×3) and cosine similarity over
   embeddings each contribute up to 30 candidates; scores are min-max
   normalized and fused **45% BM25 / 55% cosine**; up to 4 cited passages
   return. A deterministic **reranker** (query-term coverage + symbol
   match) rescores the top 10 — fusion alone rewards term density in short
   helper methods, which once ranked `charge` above `chargeWithRetry`.
   If the vector store is unavailable, retrieval falls back to BM25-only
   and reports `BM25_FALLBACK` — degraded, never silent.
4. **Embeddings** — local default is a deterministic TF-IDF hashing
   embedding (384-dim, signed buckets, L2-normalized): offline, no API
   key, same text → same vector. It captures rarity-weighted word overlap,
   **not learned semantics**. The `EmbeddingModel`/`VectorStore`
   interfaces are the seam for Pinecone integrated embedding
   (llama-text-embed-v2, namespace `rootlens-dev`) as specced in the
   submission.
5. **RCA** (`RcaService`) — bug analysis from symptom text; order analysis
   derives signals from the observed event sequence (e.g. a
   `payment_retry` event, an oversized discount) before retrieving.
   Explanations are deterministic templates over evidence — no LLM in the
   ranking loop.

## Run it

```bash
mvn spring-boot:run
# http://localhost:8080/dev     developer RCA console
# http://localhost:8080/view    dependency view (indexed chunks by file)
# http://localhost:8080/visual  index / vector inspector
```

Set `ROOTLENS_DEV_TOKEN` to require an `X-Dev-Token` header on developer
actions (reindex, bug analysis). Unset = local demo mode.

Key endpoints: `GET /api/rag/status`, `POST /api/rag/reindex`,
`GET /api/rag/index`, `GET /api/rag/chunks`,
`GET /api/rag/chunks/{index}/embedding`, `POST /api/rag/ask`,
`GET /api/bugs`, `POST /api/bugs/{id}/analyze`,
`GET /api/shop/products`, `POST /api/shop/checkout`,
`GET /api/shop/orders/{id}`, `GET /api/shop/orders/{id}/rca`.

## Evaluation (measured Dec 11, 2026)

Gold cases: the three seeded defects, three symptom phrasings each (n=9;
the submission used n=3). Symptom text never names the expected method.
Corpus: 78 method chunks (RootLens indexes its own RAG/web code too).

| Stage | Hit@1 | Hit@3 | MRR | NDCG@3 |
|---|---|---|---|---|
| BM25-only | 0.667 | 0.889 | 0.778 | 0.807 |
| Fusion 45/55 | 0.667 | 0.889 | 0.778 | 0.807 |
| Fusion + rerank | 0.667 | 0.889 | 0.778 | 0.807 |

Latency over 200 retrievals: **p50 1.31 ms, p95 2.43 ms** (measured, not
a target).

Honest readings:

- **Fusion adds nothing over BM25 on this corpus** — with a TF-IDF
  embedding, the "semantic" signal is still lexical. The ablation proves
  the value must come from a learned embedding, which is exactly the
  Pinecone seam. Keeping the fusion machinery is justified by the design,
  not by these numbers.
- **The one Hit@3 miss is a vocabulary gap**: "warehouse quantity
  unchanged after order oversold products" shares almost no terms with
  `InventoryService.reserve`. Synonym bridging is what learned embeddings
  are for.
- The reranker's win showed on the canonical payment symptom (flipping
  `chargeWithRetry` above `charge`, 1.204 vs 1.164) rather than in the
  aggregate metrics at n=9.
- Gates in `EvaluationTest` are set at measured reality (Hit@3 ≥ 0.85,
  Hit@1 ≥ 0.6), so a regression fails the build without pretending the
  vocabulary gap is closed.

## Honest limits

- In-memory telemetry and index reset on restart; reindex is manual with
  no freshness SLA (status endpoint shows last index time).
- Regex chunking, not a Java AST parser.
- Local embeddings are not learned semantics; Pinecone adapter is a seam,
  not yet wired to a live index.
- Deterministic explanations only; an LLM explainer is an optional layer,
  never the source of ranking.
- n=9 gold cases over 3 defects is still small — directionally useful,
  not statistically strong.

## Tests

17 tests, all passing: defect reproduction, chunker citations, BM25
ranking, hybrid fusion + fallback + embedding determinism, full API
surface, and the evaluation above.

```bash
mvn test
```
