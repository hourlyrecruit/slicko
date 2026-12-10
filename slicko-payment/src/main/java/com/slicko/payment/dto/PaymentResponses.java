package com.slicko.payment.dto;

import java.time.Instant;
import java.util.UUID;

public final class PaymentResponses {
    private PaymentResponses() {}

    public record Created(
        UUID paymentId, UUID orderId, String gateway, String gatewayOrderId,
        long amountPaise, String currency, String status, String checkoutKey, Instant expiresAt
    ) {}

    public record Status(
        UUID paymentId, UUID orderId, String gateway, String gatewayOrderId,
        String gatewayPaymentId, long amountPaise, String currency, String status,
        String method, Instant capturedAt, long refundedAmountPaise
    ) {}

    public record Verified(UUID paymentId, String status, Instant capturedAt) {}

    public record Refund(
        UUID refundId, UUID paymentId, long amountPaise, String status,
        String gatewayRefundId, Instant processedAt
    ) {}

    public record Page<T>(java.util.List<T> items, int page, int size, long totalElements) {}
}
