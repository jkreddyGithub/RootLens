package dev.rootlens.shop;

import dev.rootlens.shop.ShopModels.CartItem;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tracks available stock and reserves units at checkout.
 *
 * Seeded defect (inventory): reserve checks availability but never decrements
 * the available count, so the same units can be sold again and again —
 * the shop oversells any product that is checked out more than once.
 */
@Service
public class InventoryService {

    private final Map<String, Integer> availableByProduct = new ConcurrentHashMap<>();

    public void setStock(String productId, int units) {
        availableByProduct.put(productId, units);
    }

    public int available(String productId) {
        return availableByProduct.getOrDefault(productId, 0);
    }

    public boolean canFulfill(List<CartItem> items) {
        for (CartItem item : items) {
            if (available(item.productId()) < item.quantity()) {
                return false;
            }
        }
        return true;
    }

    /**
     * Reserves stock for an order. Returns false when any line cannot be
     * fulfilled. BUG: availability is validated but the reserved units are
     * never subtracted, so available() never drops after a sale.
     */
    public boolean reserve(List<CartItem> items) {
        if (!canFulfill(items)) {
            return false;
        }
        // Reservation recorded for the order; stock levels left untouched.
        return true;
    }

    public void release(List<CartItem> items) {
        for (CartItem item : items) {
            availableByProduct.merge(item.productId(), item.quantity(), Integer::sum);
        }
    }
}
