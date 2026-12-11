package com.slicko.payment.gateway;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.slicko.payment.config.PaymentProperties;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;

class SignatureVerifierTest {
    private final SignatureVerifier verifier = new SignatureVerifier(
        new PaymentProperties(
            new PaymentProperties.Razorpay("https://api.razorpay.com", "key", "checkout-secret", "webhook-secret"),
            new PaymentProperties.OrderService("http://localhost:8089"),
            new PaymentProperties.Outbox("slicko.payment.payment.v1", 1000),
            new PaymentProperties.Webhooks(1000),
            "razorpay"
        )
    );

    @Test
    void verifiesCheckoutSignature() throws Exception {
        String signature = hmac("checkout-secret", "order_1|pay_1");
        assertTrue(verifier.verifyCheckout("order_1", "pay_1", signature));
        assertFalse(verifier.verifyCheckout("order_1", "pay_2", signature));
    }

    @Test
    void verifiesWebhookAgainstExactRawBytes() throws Exception {
        byte[] body = "{\"event\":\"payment.captured\"}".getBytes(StandardCharsets.UTF_8);
        assertTrue(verifier.verifyWebhook(body, hmac("webhook-secret", body)));
        assertFalse(verifier.verifyWebhook(
            "{\"event\": \"payment.captured\"}".getBytes(StandardCharsets.UTF_8),
            hmac("webhook-secret", body)));
    }

    private String hmac(String secret, String message) throws Exception {
        return hmac(secret, message.getBytes(StandardCharsets.UTF_8));
    }

    private String hmac(String secret, byte[] message) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return HexFormat.of().formatHex(mac.doFinal(message));
    }
}
