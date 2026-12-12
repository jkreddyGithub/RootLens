package dev.rootlens.shop;

import dev.rootlens.shop.ShopModels.Cart;
import dev.rootlens.shop.ShopModels.CartItem;
import dev.rootlens.shop.ShopModels.Order;
import dev.rootlens.shop.ShopModels.OrderEvent;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Step 1 verification: checkout works end to end, events are recorded in
 * order, and each of the three seeded defects reproduces exactly as the
 * RootLens submission describes. The defect tests assert the buggy behavior
 * on purpose — they are the ground truth the RCA retrieval must later find.
 */
class ShopServiceTest {

    private ShopService newShop(PaymentService payment) {
        return new ShopService(new PricingService(), new InventoryService(), payment);
    }

    @Test
    void checkoutPlacesOrderAndRecordsEventsInOrder() {
        ShopService shop = newShop(new PaymentService());
        Order order = shop.checkout(new Cart("cust-1",
                List.of(new CartItem("p-mouse", 2)), null));

        assertEquals(9998, order.price().subtotalCents());
        assertEquals(0, order.price().discountCents());
        assertEquals(9998, order.price().totalCents());
        assertTrue(order.payment().approved());

        List<String> types = shop.eventsFor(order.id()).stream().map(OrderEvent::type).toList();
        assertEquals(List.of("checkout_started", "priced", "inventory_reserved",
                "payment_approved", "order_placed"), types);
    }

    @Test
    void couponDefectInflatesDiscountBeyondTenPercentOfSubtotal() {
        ShopService shop = newShop(new PaymentService());
        Order order = shop.checkout(new Cart("cust-2",
                List.of(new CartItem("p-keyboard", 1)), "SAVE10"));

        // Correct SAVE10 discount would be 10% of 12999 = 1299.
        // The seeded defect discounts 10% of (12999 + 599 shipping) = 1359.
        assertEquals(12999, order.price().subtotalCents());
        assertEquals(1359, order.price().discountCents());
        assertTrue(order.price().discountCents() > order.price().subtotalCents() / 10);
    }

    @Test
    void inventoryDefectAllowsOversellingTheSameUnits() {
        InventoryService inventory = new InventoryService();
        ShopService shop = new ShopService(new PricingService(), inventory, new PaymentService());

        // Headset stock is 8. Two checkouts of 8 both succeed: 16 sold of 8.
        shop.checkout(new Cart("cust-3", List.of(new CartItem("p-headset", 8)), null));
        shop.checkout(new Cart("cust-4", List.of(new CartItem("p-headset", 8)), null));

        assertEquals(8, inventory.available("p-headset"),
                "defect: availability never drops after a sale");
    }

    @Test
    void paymentDefectChargesTwiceWhenFirstAttemptTimesOutAfterCapture() {
        PaymentService payment = new PaymentService();
        payment.setFailFirstAttemptAfterCapture(true);
        ShopService shop = newShop(payment);

        Order order = shop.checkout(new Cart("cust-5",
                List.of(new CartItem("p-dock", 1)), null));

        assertTrue(order.payment().approved());
        assertEquals(2, order.payment().attempts());
        assertEquals(2, payment.totalCharges(),
                "defect: retry with a fresh idempotency key double-charges");

        List<String> types = shop.eventsFor(order.id()).stream().map(OrderEvent::type).toList();
        assertTrue(types.contains("payment_retry"));
    }
}
