package com.slicko.order.dto.response;

import com.slicko.order.enums.OrderStatus;
import com.slicko.order.enums.SellerOrderStatus;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record OrderDetailResponse(
    UUID orderId,
    String orderNumber,
    OrderStatus status,
    Instant placedAt,
    Instant confirmedAt,
    String currency,
    Amounts amounts,
    java.util.Map<String, Object> shippingAddress,
    List<SellerOrderDetailResponse> sellerOrders
) {
    public record Amounts(
        Long subtotalPaise,
        Long discountPaise,
        Long taxPaise,
        Long shippingPaise,
        Long grandTotalPaise
    ) {}

    public record SellerOrderDetailResponse(
        UUID sellerOrderId,
        String sellerName,
        SellerOrderStatus status,
        String fulfilmentType,
        Object shipment,
        List<OrderItemResponse> items,
        Long totalPaise
    ) {}

    public record OrderItemResponse(
        UUID orderItemId,
        String sku,
        String productName,
        String variantName,
        Integer quantity,
        Long unitPricePaise,
        String status
    ) {}
}
