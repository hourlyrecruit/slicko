package com.slicko.order.dto.response;

import com.slicko.order.enums.FulfilmentType;
import com.slicko.order.enums.OrderStatus;
import com.slicko.order.enums.SellerOrderStatus;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record CheckoutResponse(

    UUID orderId,
    String orderNumber,
    OrderStatus status,
    String currency,
    Long amountPaise,
    Instant reservationExpiresAt,
    PaymentResponse payment,
    List<SellerOrderCheckoutResponse> sellerOrders

) {

    public record PaymentResponse(
        UUID paymentId,
        String gateway,
        String gatewayOrderId,
        Long amountPaise,
        String currency,
        String checkoutKey
    ) {
    }

    public record SellerOrderCheckoutResponse(
        UUID sellerOrderId,
        String sellerOrderNumber,
        UUID sellerId,
        String sellerName,
        FulfilmentType fulfilmentType,
        SellerOrderStatus status,
        Long totalPaise
    ) {
    }
}
