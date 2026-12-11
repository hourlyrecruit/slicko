package com.slicko.payment.gateway;

import com.slicko.payment.config.PaymentProperties;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;

@Component
public class SignatureVerifier {
    private final PaymentProperties.Razorpay properties;
    private final boolean stubMode;

    public SignatureVerifier(PaymentProperties paymentProperties) {
        this.properties = paymentProperties.razorpay();
        this.stubMode = paymentProperties.stubMode();
    }

    public boolean verifyCheckout(String orderId, String paymentId, String signature) {
        String secret = stubMode ? StubPaymentGatewayClient.KEY_SECRET : properties.keySecret();
        return verify(secret, orderId + "|" + paymentId, signature);
    }

    public boolean verifyWebhook(byte[] body, String signature) {
        String secret = stubMode ? StubPaymentGatewayClient.WEBHOOK_SECRET : properties.webhookSecret();
        return verify(secret, body, signature);
    }

    private boolean verify(String secret, String message, String signature) {
        return verify(secret, message.getBytes(StandardCharsets.UTF_8), signature);
    }

    private boolean verify(String secret, byte[] message, String signature) {
        if (secret == null || secret.isBlank() || signature == null || signature.length() != 64) return false;
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] expected = HexFormat.of().parseHex(HexFormat.of().formatHex(mac.doFinal(message)));
            byte[] supplied;
            try {
                supplied = HexFormat.of().parseHex(signature);
            } catch (IllegalArgumentException invalidHex) {
                return false;
            }
            return MessageDigest.isEqual(expected, supplied);
        } catch (java.security.GeneralSecurityException exception) {
            throw new IllegalStateException("HMAC-SHA256 is unavailable", exception);
        }
    }
}
