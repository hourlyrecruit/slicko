package com.slicko.payment.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Pattern;
import java.util.UUID;

public final class PaymentRequests {
    private PaymentRequests() {}

    public record Create(
        @NotNull UUID orderId,
        @Positive long amountPaise,
        @NotBlank @Size(min = 3, max = 3) String currency,
        @NotNull UUID customerAuthUserId
    ) {}

    public record Verify(
        @NotBlank @Size(max = 40) @Pattern(regexp = "^order_[A-Za-z0-9]+$") String razorpayOrderId,
        @NotBlank @Size(max = 40) @Pattern(regexp = "^pay_[A-Za-z0-9]+$") String razorpayPaymentId,
        @NotBlank @Pattern(regexp = "^[a-fA-F0-9]{64}$") String razorpaySignature
    ) {}

    public record Refund(
        @NotNull UUID orderId,
        UUID sellerOrderId,
        @Positive long amountPaise,
        @NotBlank @Size(max = 40) String reasonCode,
        @Size(max = 200) String reason
    ) {}
}
