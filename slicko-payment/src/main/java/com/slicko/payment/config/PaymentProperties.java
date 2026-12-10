package com.slicko.payment.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("slicko.payment")
public record PaymentProperties(
    Razorpay razorpay,
    OrderService orderService,
    Outbox outbox,
    Webhooks webhooks
) {
    public record Razorpay(String baseUrl, String keyId, String keySecret, String webhookSecret) {}
    public record OrderService(String baseUrl) {}
    public record Outbox(String topic, long pollIntervalMs) {}
    public record Webhooks(long pollIntervalMs) {}
}
