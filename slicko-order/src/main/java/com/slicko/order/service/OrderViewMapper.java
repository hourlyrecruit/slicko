package com.slicko.order.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.slicko.order.dto.response.OrderDetailResponse;
import com.slicko.order.entity.Order;
import com.slicko.order.entity.SellerOrder;
import com.slicko.order.repository.OrderItemRepository;
import com.slicko.order.repository.SellerOrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class OrderViewMapper {
    private final SellerOrderRepository sellerOrderRepository;
    private final OrderItemRepository orderItemRepository;
    private final ObjectMapper objectMapper;

    public OrderDetailResponse toDetail(Order order) {
        // Read the stored snapshot into a plain Map. A JsonNode field here is
        // written out as node internals (array/bigDecimal/...) because the
        // HTTP converter cannot serialize the Jackson type.
        java.util.Map<String, Object> address;
        try {
            address = objectMapper.readValue(
                order.getShippingAddressSnapshot(),
                new com.fasterxml.jackson.core.type.TypeReference<java.util.Map<String, Object>>() {});
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Stored order address snapshot is invalid", exception);
        }
        var sellerOrders = sellerOrderRepository.findByOrder_Id(order.getId()).stream()
            .map(this::toSellerOrderDetail)
            .toList();
        return new OrderDetailResponse(
            order.getPublicId(),
            order.getOrderNumber(),
            order.getStatus(),
            order.getPlacedAt(),
            order.getConfirmedAt(),
            order.getCurrency(),
            new OrderDetailResponse.Amounts(
                order.getSubtotalPaise(),
                order.getDiscountPaise(),
                order.getTaxPaise(),
                order.getShippingPaise(),
                order.getGrandTotalPaise()),
            address,
            sellerOrders);
    }

    private OrderDetailResponse.SellerOrderDetailResponse toSellerOrderDetail(SellerOrder sellerOrder) {
        var items = orderItemRepository.findBySellerOrder_Id(sellerOrder.getId()).stream()
            .map(item -> new OrderDetailResponse.OrderItemResponse(
                item.getPublicId(),
                item.getSku(),
                item.getProductNameSnapshot(),
                item.getVariantNameSnapshot(),
                item.getQuantity(),
                item.getUnitPricePaise(),
                item.getStatus().name()))
            .toList();
        return new OrderDetailResponse.SellerOrderDetailResponse(
            sellerOrder.getPublicId(),
            sellerOrder.getSellerNameSnapshot(),
            sellerOrder.getStatus(),
            sellerOrder.getFulfilmentType().name(),
            null,
            items,
            sellerOrder.getTotalPaise());
    }
}
