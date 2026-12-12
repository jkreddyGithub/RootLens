package dev.rootlens.shop;

import dev.rootlens.shop.ShopModels.Cart;
import dev.rootlens.shop.ShopModels.CartItem;
import dev.rootlens.shop.ShopModels.PriceBreakdown;
import dev.rootlens.shop.ShopModels.Product;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * Prices a cart: subtotal from the catalog, then coupon discount.
 *
 * Seeded defect (coupon): SAVE10 is meant to take 10% off the subtotal, but
 * applyCoupon computes the discount on the subtotal PLUS a shipping estimate
 * that checkout never adds, so customers are discounted more than intended
 * and the order total no longer reconciles with the line items.
 */
@Service
public class PricingService {

    static final long SHIPPING_ESTIMATE_CENTS = 599;

    private final Map<String, Integer> couponPercentByCode = Map.of(
            "SAVE10", 10,
            "SAVE20", 20
    );

    public PriceBreakdown price(Cart cart, Map<String, Product> catalog) {
        long subtotal = subtotalCents(cart, catalog);
        long discount = applyCoupon(subtotal, cart.couponCode());
        long total = Math.max(0, subtotal - discount);
        return new PriceBreakdown(subtotal, discount, total);
    }

    public long subtotalCents(Cart cart, Map<String, Product> catalog) {
        long subtotal = 0;
        for (CartItem item : cart.items()) {
            Product product = catalog.get(item.productId());
            if (product == null) {
                throw new IllegalArgumentException("Unknown product: " + item.productId());
            }
            subtotal += product.priceCents() * item.quantity();
        }
        return subtotal;
    }

    /**
     * Returns the coupon discount in cents for the given subtotal.
     * BUG: the percentage is applied to subtotal + shipping estimate instead
     * of the subtotal alone, inflating every percentage-coupon discount.
     */
    public long applyCoupon(long subtotalCents, String couponCode) {
        if (couponCode == null || couponCode.isBlank()) {
            return 0;
        }
        Integer percent = couponPercentByCode.get(couponCode.trim().toUpperCase());
        if (percent == null) {
            return 0;
        }
        long discountBase = subtotalCents + SHIPPING_ESTIMATE_CENTS;
        return discountBase * percent / 100;
    }

    public boolean isKnownCoupon(String couponCode) {
        return couponCode != null && couponPercentByCode.containsKey(couponCode.trim().toUpperCase());
    }
}
