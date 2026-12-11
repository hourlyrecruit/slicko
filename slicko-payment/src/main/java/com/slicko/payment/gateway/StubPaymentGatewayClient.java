package com.slicko.payment.gateway;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.slicko.common.error.UpstreamUnavailableException;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Local stub for Razorpay, for local tests only. It keeps orders and payments
 * in memory and answers in the same shape as the real gateway. It makes no
 * network call and moves no money.
 *
 * <p>Turn it on with slicko.payment.gateway-mode=stub. In this mode
 * {@code SignatureVerifier} uses these fixed local secrets:
 * key secret "local-stub-key-secret", webhook secret
 * "local-stub-webhook-secret", key id "rzp_test_local_stub". The mode is off
 * by default, and the service refuses to start in stub mode if the active
 * Spring profile is prod or production.
 *
 * <p>To complete a payment in a test, call createOrder, then getPayment for
 * the created order id. The payment id is "pay_" plus the first 14 hex chars
 * of sha256(orderId). The checkout signature is the hex HmacSHA256 of
 * "orderId|paymentId" with the stub key secret.
 */
@Component
@ConditionalOnProperty(prefix = "slicko.payment", name = "gateway-mode", havingValue = "stub")
public class StubPaymentGatewayClient implements PaymentGatewayClient {

    public static final String KEY_ID = "rzp_test_local_stub";
    public static final String KEY_SECRET = "local-stub-key-secret";
    public static final String WEBHOOK_SECRET = "local-stub-webhook-secret";

    private record StoredOrder(String id, long amount, String currency, String receipt,
                               long expireBy, String status) {}

    private final ObjectMapper objectMapper;
    private final Map<String, StoredOrder> orders = new ConcurrentHashMap<>();
    private final Map<String, StoredOrder> payments = new ConcurrentHashMap<>();

    public StubPaymentGatewayClient(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public JsonNode createOrder(long amountPaise, String currency, String receipt,
                                String idempotencyKey, Instant expiresAt) {
        if (amountPaise <= 0 || currency == null || currency.isBlank()) {
            throw new UpstreamUnavailableException("Payment gateway request failed");
        }
        String source = (idempotencyKey != null && !idempotencyKey.isBlank())
            ? idempotencyKey
            : String.valueOf(receipt);
        String orderId = "order_" + hex(source).substring(0, 14);
        StoredOrder stored = new StoredOrder(orderId, amountPaise, currency, receipt,
            expiresAt == null ? 0 : expiresAt.getEpochSecond(), "created");
        StoredOrder prior = orders.putIfAbsent(orderId, stored);
        ObjectNode node = objectMapper.createObjectNode();
        node.put("id", stored.id());
        node.put("amount", stored.amount());
        node.put("currency", stored.currency());
        node.put("receipt", stored.receipt() == null ? "" : stored.receipt());
        node.put("status", "created");
        if (prior != null) {
            node.put("amount", prior.amount());
            node.put("currency", prior.currency());
            node.put("receipt", prior.receipt() == null ? "" : prior.receipt());
            return node;
        }
        return node;
    }

    @Override
    public JsonNode getPayment(String paymentId) {
        if (paymentId == null || !paymentId.matches("^pay_[A-Za-z0-9]+$")) {
            throw new UpstreamUnavailableException("Payment gateway request failed");
        }
        String suffix = paymentId.substring(4);
        for (StoredOrder order : orders.values()) {
            String expected = hex(order.id()).substring(0, 14);
            if (expected.equals(suffix)) {
                StoredOrder prior = payments.putIfAbsent(paymentId, order);
                StoredOrder stored = prior != null ? prior : order;
                ObjectNode node = objectMapper.createObjectNode();
                node.put("id", paymentId);
                node.put("order_id", stored.id());
                node.put("amount", stored.amount());
                node.put("currency", stored.currency());
                node.put("status", "captured");
                node.put("method", "card");
                return node;
            }
        }
        throw new UpstreamUnavailableException("Payment gateway request failed");
    }

    @Override
    public JsonNode refund(String paymentId, long amountPaise, String idempotencyKey, String reason) {
        if (paymentId == null || amountPaise <= 0) {
            throw new UpstreamUnavailableException("Payment gateway request failed");
        }
        ObjectNode node = objectMapper.createObjectNode();
        node.put("id", "rfnd_" + hex((idempotencyKey == null ? paymentId : idempotencyKey)).substring(0, 14));
        node.put("payment_id", paymentId);
        node.put("amount", amountPaise);
        node.put("status", "processed");
        return node;
    }

    private String hex(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }
}
