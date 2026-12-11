package com.slicko.payment.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("slicko.payment")
public record PaymentProperties(
    Razorpay razorpay,
    OrderService orderService,
    Outbox outbox,
    Webhooks webhooks,
    @DefaultValue("razorpay") String gatewayMode
) {
    public boolean stubMode() {
        return "stub".equalsIgnoreCase(gatewayMode);
    }

    public record Razorpay(String baseUrl, String keyId, String keySecret, String webhookSecret) {}
    public record OrderService(String baseUrl) {}
    public record Outbox(String topic, long pollIntervalMs) {}
    public record Webhooks(long pollIntervalMs) {}
}
