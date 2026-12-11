package com.slicko.payment.gateway;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.slicko.payment.config.PaymentProperties;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;

class StubPaymentGatewayClientTest {

    @Test
    void createsOrderWithAmountCurrencyReceiptAndStatus() {
        StubPaymentGatewayClient client = new StubPaymentGatewayClient(new ObjectMapper());
        var order = client.createOrder(6250, "INR", "order-1", "idem-1", Instant.ofEpochSecond(1790000000L));
        assertTrue(order.path("id").asText().matches("^order_[A-Za-z0-9]+$"));
        assertEquals(6250, order.path("amount").asLong());
        assertEquals("INR", order.path("currency").asText());
        assertEquals("order-1", order.path("receipt").asText());
        assertEquals("created", order.path("status").asText());
    }

    @Test
    void sameIdempotencyKeyReturnsSameOrder() {
        StubPaymentGatewayClient client = new StubPaymentGatewayClient(new ObjectMapper());
        var first = client.createOrder(100, "INR", "r-1", "same-key", Instant.ofEpochSecond(1790000000L));
        var second = client.createOrder(100, "INR", "r-1", "same-key", Instant.ofEpochSecond(1790000000L));
        assertEquals(first.path("id").asText(), second.path("id").asText());
    }

    @Test
    void getPaymentReturnsCapturedPaymentForCreatedOrder() throws Exception {
        StubPaymentGatewayClient client = new StubPaymentGatewayClient(new ObjectMapper());
        var order = client.createOrder(6250, "INR", "order-1", "idem-2", Instant.ofEpochSecond(1790000000L));
        String orderId = order.path("id").asText();
        String paymentId = "pay_" + hex(orderId).substring(0, 14);
        var payment = client.getPayment(paymentId);
        assertEquals(orderId, payment.path("order_id").asText());
        assertEquals(6250, payment.path("amount").asLong());
        assertEquals("INR", payment.path("currency").asText());
        assertEquals("captured", payment.path("status").asText());
    }

    @Test
    void refundReturnsProcessedRefund() {
        StubPaymentGatewayClient client = new StubPaymentGatewayClient(new ObjectMapper());
        var refund = client.refund("pay_abc123", 500, "refund-key-1", "customer request");
        assertTrue(refund.path("id").asText().matches("^rfnd_[A-Za-z0-9]+$"));
        assertEquals(500, refund.path("amount").asLong());
        assertEquals("processed", refund.path("status").asText());
    }

    @Test
    void checkoutSignatureVerifiesWithStubSecret() throws Exception {
        PaymentProperties properties = new PaymentProperties(
            new PaymentProperties.Razorpay("https://api.razorpay.com", "", "", ""),
            new PaymentProperties.OrderService("http://order.test"),
            new PaymentProperties.Outbox("slicko.payment.payment.v1", 1000),
            new PaymentProperties.Webhooks(1000),
            "stub");
        SignatureVerifier verifier = new SignatureVerifier(properties);
        String orderId = "order_abc123";
        String paymentId = "pay_def456";
        String signature = sign(StubPaymentGatewayClient.KEY_SECRET, orderId + "|" + paymentId);
        assertTrue(verifier.verifyCheckout(orderId, paymentId, signature));
        String wrong = sign("wrong-secret", orderId + "|" + paymentId);
        assertEquals(false, verifier.verifyCheckout(orderId, paymentId, wrong));
    }

    private String hex(String value) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
            .digest(value.getBytes(StandardCharsets.UTF_8)));
    }

    private String sign(String secret, String message) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return HexFormat.of().formatHex(mac.doFinal(message.getBytes(StandardCharsets.UTF_8)));
    }
}
