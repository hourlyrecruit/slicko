package com.slicko.order.dto.response;

import com.slicko.order.enums.FulfilmentType;
import com.slicko.order.enums.SellerOrderStatus;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record SellerOrderResponse(

    UUID sellerOrderId,
    String sellerOrderNumber,
    UUID orderId,
    UUID sellerId,
    String sellerName,
    FulfilmentType fulfilmentType,
    SellerOrderStatus status,
    Long subtotalPaise,
    Long discountPaise,
    Long taxPaise,
    Long shippingPaise,
    Long totalPaise,
    Instant createdAt,
    List<OrderDetailResponse.OrderItemResponse> items
) {
}
