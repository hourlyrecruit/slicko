package com.slicko.order.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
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
        JsonNode address;
        try {
            address = objectMapper.readTree(order.getShippingAddressSnapshot());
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
