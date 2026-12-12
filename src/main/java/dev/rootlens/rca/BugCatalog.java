package dev.rootlens.rca;

import java.util.List;

/**
 * The three seeded defects, as a developer would report them: symptom in
 * plain words, expected method kept aside for evaluation. The symptom text
 * is the retrieval query — it must not name the method, or the evaluation
 * would be circular.
 */
public final class BugCatalog {

    public record Bug(String id, String title, String symptom, String expectedSymbol) {
    }

    public static final List<Bug> BUGS = List.of(
            new Bug("coupon",
                    "Coupon discount is larger than the advertised percentage",
                    "coupon discount larger than ten percent of subtotal shipping estimate included in discount base",
                    "PricingService.applyCoupon"),
            new Bug("payment",
                    "Customer charged twice after a payment timeout",
                    "payment retry after timeout capture double charge idempotency key changed between attempts",
                    "PaymentService.chargeWithRetry"),
            new Bug("inventory",
                    "Same stock sells again and again, overselling inventory",
                    "inventory reserve stock never decrements available units oversell same items sold twice",
                    "InventoryService.reserve"));

    private BugCatalog() {
    }

    public static Bug byId(String id) {
        return BUGS.stream()
                .filter(b -> b.id().equals(id))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown bug: " + id));
    }
}
