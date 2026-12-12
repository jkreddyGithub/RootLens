package dev.rootlens.shop;

import dev.rootlens.shop.ShopModels.Cart;
import dev.rootlens.shop.ShopModels.Order;
import dev.rootlens.shop.ShopModels.OrderEvent;
import dev.rootlens.shop.ShopModels.PaymentResult;
import dev.rootlens.shop.ShopModels.PriceBreakdown;
import dev.rootlens.shop.ShopModels.Product;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Coordinates checkout across pricing, inventory, and payment, and records
 * the observed event sequence for every order. Events are in-memory demo
 * telemetry: they reset when the application restarts.
 */
@Service
public class ShopService {

    private final PricingService pricing;
    private final InventoryService inventory;
    private final PaymentService payment;

    private final Map<String, Product> catalog = new ConcurrentHashMap<>();
    private final Map<String, Order> orders = new ConcurrentHashMap<>();
    private final List<OrderEvent> events = new CopyOnWriteArrayList<>();

    public ShopService(PricingService pricing, InventoryService inventory, PaymentService payment) {
        this.pricing = pricing;
        this.inventory = inventory;
        this.payment = payment;
        seedCatalog();
    }

    private void seedCatalog() {
        addProduct(new Product("p-keyboard", "Mechanical Keyboard", 12999), 25);
        addProduct(new Product("p-mouse", "Wireless Mouse", 4999), 40);
        addProduct(new Product("p-monitor", "27-inch Monitor", 29999), 12);
        addProduct(new Product("p-headset", "Noise-Cancelling Headset", 19999), 8);
        addProduct(new Product("p-dock", "USB-C Docking Station", 15999), 15);
    }

    private void addProduct(Product product, int stock) {
        catalog.put(product.id(), product);
        inventory.setStock(product.id(), stock);
    }

    public List<Product> products() {
        return List.copyOf(catalog.values());
    }

    public Map<String, Product> catalog() {
        return Map.copyOf(catalog);
    }

    public Order checkout(Cart cart) {
        String orderId = "ord-" + UUID.randomUUID().toString().substring(0, 8);
        record(orderId, "checkout_started", "customer=" + cart.customerId());

        PriceBreakdown price = pricing.price(cart, catalog);
        if (cart.couponCode() != null && !cart.couponCode().isBlank()) {
            record(orderId, "coupon_applied",
                    "code=" + cart.couponCode() + " discountCents=" + price.discountCents());
        }
        record(orderId, "priced", "subtotalCents=" + price.subtotalCents()
                + " totalCents=" + price.totalCents());

        if (!inventory.reserve(cart.items())) {
            record(orderId, "inventory_rejected", "insufficient stock");
            throw new IllegalStateException("Insufficient stock for order " + orderId);
        }
        record(orderId, "inventory_reserved", "lines=" + cart.items().size());

        PaymentResult paymentResult = payment.chargeWithRetry(orderId, price.totalCents());
        if (paymentResult.attempts() > 1) {
            record(orderId, "payment_retry", "attempts=" + paymentResult.attempts());
        }
        record(orderId, "payment_approved",
                "txn=" + paymentResult.transactionId() + " chargedCents=" + paymentResult.chargedCents());

        Order order = new Order(orderId, cart.customerId(), cart.items(), price, paymentResult, Instant.now());
        orders.put(orderId, order);
        record(orderId, "order_placed", "totalCents=" + price.totalCents());
        return order;
    }

    private void record(String orderId, String type, String detail) {
        events.add(new OrderEvent(orderId, type, detail, Instant.now()));
    }

    public Order order(String orderId) {
        return orders.get(orderId);
    }

    public List<Order> orders() {
        return List.copyOf(orders.values());
    }

    /** Observed events for one order, in timestamp order. */
    public List<OrderEvent> eventsFor(String orderId) {
        List<OrderEvent> result = new ArrayList<>();
        for (OrderEvent event : events) {
            if (event.orderId().equals(orderId)) {
                result.add(event);
            }
        }
        result.sort((a, b) -> a.at().compareTo(b.at()));
        return result;
    }

    public List<OrderEvent> allEvents() {
        return List.copyOf(events);
    }
}
