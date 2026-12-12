package dev.rootlens.shop;

import java.time.Instant;
import java.util.List;

/**
 * Domain records for the RootLens demo shopping application.
 * Money is carried in whole cents to keep arithmetic exact and testable.
 */
public final class ShopModels {

    private ShopModels() {
    }

    public record Product(String id, String name, long priceCents) {
    }

    public record CartItem(String productId, int quantity) {
    }

    public record Cart(String customerId, List<CartItem> items, String couponCode) {
    }

    public record PriceBreakdown(long subtotalCents, long discountCents, long totalCents) {
    }

    public record PaymentResult(boolean approved, String transactionId, int attempts, long chargedCents) {
    }

    public record Order(String id, String customerId, List<CartItem> items,
                        PriceBreakdown price, PaymentResult payment, Instant placedAt) {
    }

    /**
     * One observed runtime event. Events are the telemetry half of RootLens:
     * the RCA console orders them by timestamp and derives signals from them.
     */
    public record OrderEvent(String orderId, String type, String detail, Instant at) {
    }
}
