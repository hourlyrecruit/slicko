package com.slicko.order.controller.internal;

import com.slicko.order.dto.response.ApiResponse;
import com.slicko.order.dto.response.OrderSummaryResponse;
import com.slicko.order.dto.response.SellerOrderResponse;
import com.slicko.order.entity.Order;
import com.slicko.order.entity.SellerOrder;
import com.slicko.order.exception.ResourceNotFoundException;
import com.slicko.order.exception.OrderServiceException;
import com.slicko.order.exception.ErrorCode;
import com.slicko.order.repository.OrderRepository;
import com.slicko.order.repository.SellerOrderRepository;
import com.slicko.order.repository.OrderItemRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/internal/v1/orders")
@RequiredArgsConstructor
public class InternalOrderController {

    private final OrderRepository orderRepository;
    private final SellerOrderRepository sellerOrderRepository;
    private final OrderItemRepository orderItemRepository;

    @GetMapping("/{orderId}/payment-context")
    public ResponseEntity<ApiResponse<PaymentContext>> paymentContext(@PathVariable UUID orderId) {
        Order order = orderRepository.findByPublicId(orderId)
            .orElseThrow(() -> new ResourceNotFoundException("Order not found"));
        if (order.getStatus() != com.slicko.order.enums.OrderStatus.PAYMENT_PENDING
            && order.getStatus() != com.slicko.order.enums.OrderStatus.INVENTORY_RESERVED) {
            throw new OrderServiceException(ErrorCode.ORDER_NOT_PAYABLE,
                "Order is not payable", HttpStatus.CONFLICT);
        }
        PaymentContext context = new PaymentContext(
            order.getPublicId(), order.getOrderNumber(), order.getGrandTotalPaise(),
            order.getCurrency(), order.getStatus(), order.getCustomerAuthUserId());
        return ResponseEntity.ok(new ApiResponse<>(context,
            new ApiResponse.Meta(UUID.randomUUID().toString())));
    }

    @GetMapping("/seller-orders/{sellerOrderId}")
    @Transactional(readOnly = true)
    public ResponseEntity<ApiResponse<SellerOrderResponse>> sellerOrder(@PathVariable UUID sellerOrderId) {
        SellerOrder sellerOrder = sellerOrderRepository.findByPublicId(sellerOrderId)
            .orElseThrow(() -> new ResourceNotFoundException("Seller order not found"));
        var items = orderItemRepository.findBySellerOrder_Id(sellerOrder.getId()).stream()
            .map(item -> new com.slicko.order.dto.response.OrderDetailResponse.OrderItemResponse(
                item.getPublicId(), item.getSku(), item.getProductNameSnapshot(),
                item.getVariantNameSnapshot(), item.getQuantity(), item.getUnitPricePaise(),
                item.getStatus().name()))
            .toList();
        SellerOrderResponse response = new SellerOrderResponse(
            sellerOrder.getPublicId(), sellerOrder.getSellerOrderNumber(),
            sellerOrder.getOrder().getPublicId(), sellerOrder.getSellerId(),
            sellerOrder.getSellerNameSnapshot(), sellerOrder.getFulfilmentType(),
            sellerOrder.getStatus(), sellerOrder.getSubtotalPaise(),
            sellerOrder.getDiscountPaise(), sellerOrder.getTaxPaise(),
            sellerOrder.getShippingPaise(), sellerOrder.getTotalPaise(),
            sellerOrder.getCreatedAt(), items);
        return ResponseEntity.ok(new ApiResponse<>(response,
            new ApiResponse.Meta(UUID.randomUUID().toString())));
    }

    @GetMapping("/{orderId}/summary")
    @Transactional(readOnly = true)
    public ResponseEntity<ApiResponse<OrderSummaryResponse>> summary(@PathVariable UUID orderId) {
        Order order = orderRepository.findByPublicId(orderId)
            .orElseThrow(() -> new ResourceNotFoundException("Order not found"));
        OrderSummaryResponse response = new OrderSummaryResponse(
            order.getPublicId(), order.getOrderNumber(), order.getStatus(),
            order.getGrandTotalPaise(), order.getCurrency(), order.getPlacedAt());
        return ResponseEntity.ok(new ApiResponse<>(response,
            new ApiResponse.Meta(UUID.randomUUID().toString())));
    }

    public record PaymentContext(
        UUID orderId,
        String orderNumber,
        Long amountPaise,
        String currency,
        com.slicko.order.enums.OrderStatus status,
        UUID customerAuthUserId
    ) {}
}
