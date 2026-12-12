package dev.rootlens.web;

import dev.rootlens.rca.BugCatalog;
import dev.rootlens.rca.RcaService;
import dev.rootlens.shop.ShopModels.Cart;
import dev.rootlens.shop.ShopModels.Order;
import dev.rootlens.shop.ShopModels.OrderEvent;
import dev.rootlens.shop.ShopModels.Product;
import dev.rootlens.shop.ShopService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

/** Storefront API plus bug analysis endpoints from the submission. */
@RestController
public class ShopAndBugController {

    private final ShopService shop;
    private final RcaService rca;
    private final DevAccess devAccess;

    public ShopAndBugController(ShopService shop, RcaService rca, DevAccess devAccess) {
        this.shop = shop;
        this.rca = rca;
        this.devAccess = devAccess;
    }

    @GetMapping("/api/shop/products")
    public List<Product> products() {
        return shop.products();
    }

    @PostMapping("/api/shop/checkout")
    public Order checkout(@RequestBody Cart cart) {
        return shop.checkout(cart);
    }

    @GetMapping("/api/shop/orders")
    public List<Order> orders() {
        return shop.orders();
    }

    @GetMapping("/api/shop/orders/{id}")
    public Map<String, Object> order(@PathVariable String id) {
        Order order = shop.order(id);
        if (order == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No order " + id);
        }
        List<OrderEvent> events = shop.eventsFor(id);
        return Map.of("order", order, "events", events);
    }

    @GetMapping("/api/shop/orders/{id}/rca")
    public RcaService.Analysis orderRca(@PathVariable String id) {
        try {
            return rca.analyzeOrder(id);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, e.getMessage());
        }
    }

    @GetMapping("/api/bugs")
    public List<Map<String, String>> bugs() {
        return BugCatalog.BUGS.stream()
                .map(b -> Map.of("id", b.id(), "title", b.title(), "symptom", b.symptom()))
                .toList();
    }

    @PostMapping("/api/bugs/{id}/analyze")
    public RcaService.Analysis analyzeBug(
            @PathVariable String id,
            @RequestHeader(value = "X-Dev-Token", required = false) String token) {
        devAccess.require(token);
        try {
            return rca.analyzeBug(id);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, e.getMessage());
        }
    }
}
