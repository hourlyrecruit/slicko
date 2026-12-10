package com.slicko.order.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

public record CheckoutRequest(

    @NotNull(message = "Address ID is required")
    UUID addressId,

    @NotEmpty(message = "At least one checkout line is required")
    @Size(max = 50, message = "Maximum 50 checkout lines allowed")
    List<@Valid CheckoutLineRequest> lines,

    @NotNull(message = "Payment method is required")
    PaymentMethod paymentMethod

) {
    public enum PaymentMethod {
        RAZORPAY
    }
}
