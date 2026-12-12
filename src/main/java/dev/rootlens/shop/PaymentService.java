package dev.rootlens.shop;

import dev.rootlens.shop.ShopModels.PaymentResult;
import org.springframework.stereotype.Service;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Simulated payment gateway with one automatic retry on a transient failure.
 *
 * Seeded defect (payment): when the first charge attempt times out after the
 * gateway has actually captured the funds, chargeWithRetry retries with a
 * brand-new idempotency key instead of reusing the original one, so the
 * customer is charged twice for the same order.
 */
@Service
public class PaymentService {

    private final AtomicInteger chargeCount = new AtomicInteger();

    /** Test/demo hook: when true, the first attempt captures then "times out". */
    private volatile boolean failFirstAttemptAfterCapture;

    public void setFailFirstAttemptAfterCapture(boolean value) {
        this.failFirstAttemptAfterCapture = value;
    }

    public int totalCharges() {
        return chargeCount.get();
    }

    /**
     * Charges the customer, retrying once on a transient gateway timeout.
     * BUG: the retry generates a fresh idempotency key, defeating the
     * gateway's duplicate protection when the first attempt actually captured.
     */
    public PaymentResult chargeWithRetry(String orderId, long amountCents) {
        String idempotencyKey = UUID.randomUUID().toString();
        try {
            return charge(orderId, amountCents, idempotencyKey, true);
        } catch (GatewayTimeoutException timeout) {
            String retryKey = UUID.randomUUID().toString();
            return charge(orderId, amountCents, retryKey, false);
        }
    }

    private PaymentResult charge(String orderId, long amountCents, String idempotencyKey, boolean firstAttempt) {
        chargeCount.incrementAndGet();
        if (firstAttempt && failFirstAttemptAfterCapture) {
            // Funds captured at the gateway, but the response is lost.
            throw new GatewayTimeoutException("Gateway timed out after capture for order " + orderId);
        }
        return new PaymentResult(true, "txn-" + idempotencyKey.substring(0, 8),
                firstAttempt ? 1 : 2, amountCents);
    }

    static final class GatewayTimeoutException extends RuntimeException {
        GatewayTimeoutException(String message) {
            super(message);
        }
    }
}
