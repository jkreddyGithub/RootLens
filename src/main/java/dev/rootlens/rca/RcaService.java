package dev.rootlens.rca;

import dev.rootlens.rag.HybridRetriever.Passage;
import dev.rootlens.rag.HybridRetriever.Result;
import dev.rootlens.rag.RagIndexService;
import dev.rootlens.shop.ShopModels.Order;
import dev.rootlens.shop.ShopModels.OrderEvent;
import dev.rootlens.shop.ShopService;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * Root-cause analysis: correlate observed telemetry with retrieved code.
 *
 * Explanations are deterministic templates over retrieved evidence, as in
 * the submission's evaluation setup — no LLM in the loop, so every claim in
 * the explanation traces to a cited passage or an observed event. An LLM
 * explainer (Ollama) is an optional layer on top, never the source of the
 * ranking.
 */
@Service
public class RcaService {

    public record Analysis(String subject, String mode, String query,
                           List<String> signals, List<Passage> passages,
                           String explanation) {
    }

    private final RagIndexService ragIndex;
    private final ShopService shop;

    public RcaService(RagIndexService ragIndex, ShopService shop) {
        this.ragIndex = ragIndex;
        this.shop = shop;
    }

    public Analysis analyzeBug(String bugId) {
        BugCatalog.Bug bug = BugCatalog.byId(bugId);
        Result result = ragIndex.retrieve(bug.symptom(), 4);
        String explanation = explain(bug.title(), List.of(), result);
        return new Analysis("bug:" + bug.id(), result.mode().name(), bug.symptom(),
                List.of(), result.passages(), explanation);
    }

    public Analysis analyzeOrder(String orderId) {
        Order order = shop.order(orderId);
        if (order == null) {
            throw new IllegalArgumentException("Unknown order: " + orderId);
        }
        List<OrderEvent> events = shop.eventsFor(orderId);
        List<String> signals = deriveSignals(order, events);
        String query = signals.isEmpty()
                ? "checkout order placed payment approved inventory reserved"
                : String.join(" ", signals);
        Result result = ragIndex.retrieve(query, 4);
        String explanation = explain("Order " + orderId, signals, result);
        return new Analysis("order:" + orderId, result.mode().name(), query,
                signals, result.passages(), explanation);
    }

    /** Signals are read off the observed event sequence, never assumed. */
    List<String> deriveSignals(Order order, List<OrderEvent> events) {
        List<String> signals = new ArrayList<>();
        for (OrderEvent event : events) {
            switch (event.type()) {
                case "payment_retry" -> signals.add(
                        "payment retry timeout capture double charge idempotency key");
                case "coupon_applied" -> {
                    if (order.price().discountCents() * 10 > order.price().subtotalCents()
                            && order.price().subtotalCents() > 0) {
                        signals.add("coupon discount larger than ten percent of subtotal shipping");
                    }
                }
                case "inventory_reserved" -> signals.add(
                        "inventory reserve stock decrements available units");
                default -> {
                    // Other events are context, not signals.
                }
            }
        }
        return signals.stream().distinct().toList();
    }

    private String explain(String subject, List<String> signals, Result result) {
        if (result.passages().isEmpty()) {
            return subject + ": no code passage matched the observed signals. "
                    + "Retrieval mode " + result.mode() + ". Widen the symptom description or reindex.";
        }
        Passage top = result.passages().get(0);
        StringBuilder text = new StringBuilder();
        text.append(subject).append(" — most likely cause: ")
                .append(top.chunk().symbol())
                .append(" at ").append(top.citation()).append(". ");
        if (!signals.isEmpty()) {
            text.append("Observed signals: ").append(String.join("; ", signals)).append(". ");
        }
        text.append("Retrieval mode ").append(result.mode())
                .append(", fused score ").append(String.format("%.3f", top.fusedScore()))
                .append(" (BM25 ").append(String.format("%.3f", top.bm25Score()))
                .append(", cosine ").append(String.format("%.3f", top.cosineScore())).append("). ");
        if (result.passages().size() > 1) {
            text.append("Also consider: ");
            for (int i = 1; i < result.passages().size(); i++) {
                Passage p = result.passages().get(i);
                text.append(p.chunk().symbol()).append(" (").append(p.citation()).append(")");
                text.append(i < result.passages().size() - 1 ? ", " : ".");
            }
        }
        return text.toString();
    }
}
