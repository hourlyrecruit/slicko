package com.slicko.order.controller;

import com.slicko.order.dto.request.ReturnRequest;
import com.slicko.order.dto.request.CancelRequest;
import com.slicko.order.dto.response.*;
import com.slicko.order.entity.*;
import com.slicko.order.enums.*;
import com.slicko.order.exception.ResourceNotFoundException;
import com.slicko.order.exception.OrderServiceException;
import com.slicko.order.exception.ErrorCode;
import com.slicko.order.repository.*;
import com.slicko.order.service.OrderViewMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.*;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.*;

@RestController
@RequestMapping("/api/v1/orders")
@RequiredArgsConstructor
@Validated
public class CustomerOrderController {

    private final OrderRepository orderRepository;
    private final SellerOrderRepository sellerOrderRepository;
    private final OrderItemRepository orderItemRepository;
    private final CancellationRepository cancellationRepository;
    private final ReturnRepository returnRepository;
    private final OrderViewMapper orderViewMapper;

    @GetMapping
    public ResponseEntity<Page<OrderSummaryResponse>> list(
        @RequestParam(required = false) OrderStatus status,
        @RequestParam(defaultValue = "0") @Min(0) int page,
        @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
        @AuthenticationPrincipal Jwt jwt
    ) {
        UUID customerId = UUID.fromString(jwt.getSubject());
        Pageable pageable = PageRequest.of(page, Math.min(size, 100), Sort.by(Sort.Direction.DESC, "placedAt"));
        Page<Order> orders = status == null
            ? orderRepository.findByCustomerAuthUserId(customerId, pageable)
            : orderRepository.findByCustomerAuthUserIdAndStatus(customerId, status, pageable);
        Page<OrderSummaryResponse> body = orders.map(order ->
            new OrderSummaryResponse(order.getPublicId(), order.getOrderNumber(), order.getStatus(),
                order.getGrandTotalPaise(), order.getCurrency(), order.getPlacedAt()));
        return ResponseEntity.ok(body);
    }

    @GetMapping("/{orderId}")
    @Transactional(readOnly = true)
    public ResponseEntity<ApiResponse<OrderDetailResponse>> detail(
        @PathVariable UUID orderId,
        @AuthenticationPrincipal Jwt jwt
    ) {
        UUID customerId = UUID.fromString(jwt.getSubject());
        Order order = orderRepository.findByPublicId(orderId)
            .filter(item -> item.getCustomerAuthUserId().equals(customerId))
            .orElseThrow(() -> new ResourceNotFoundException("Order not found"));

        OrderDetailResponse response = orderViewMapper.toDetail(order);
        return ResponseEntity.ok(new ApiResponse<>(response,
            new ApiResponse.Meta(UUID.randomUUID().toString())));
    }

    @PostMapping("/{orderId}/cancel")
    @Transactional
    public ResponseEntity<ApiResponse<CancellationResponse>> cancel(
        @PathVariable UUID orderId,
        @Valid @RequestBody CancelRequest request,
        @AuthenticationPrincipal Jwt jwt
    ) {
        UUID customerId = UUID.fromString(jwt.getSubject());
        Order order = orderRepository.findByPublicId(orderId)
            .filter(item -> item.getCustomerAuthUserId().equals(customerId))
            .orElseThrow(() -> new ResourceNotFoundException("Order not found"));

        SellerOrder target = null;
        if (request.scope() == com.slicko.order.enums.CancellationScope.SELLER_ORDER) {
            target = sellerOrderRepository.findByPublicId(request.sellerOrderId())
                .filter(seller -> seller.getOrder().getId().equals(order.getId()))
                .orElseThrow(() -> new ResourceNotFoundException("Seller order not found"));
            if (target.getStatus() != SellerOrderStatus.CONFIRMED
                && target.getStatus() != SellerOrderStatus.PROCESSING
                && target.getStatus() != SellerOrderStatus.CREATED) {
                throw new OrderServiceException(ErrorCode.INVALID_STATE_TRANSITION,
                    "Cancellation is not allowed", HttpStatus.CONFLICT);
            }
            target.setStatus(SellerOrderStatus.CANCELLED);
            target.setCancelledAt(Instant.now());
            sellerOrderRepository.save(target);
        }

        CancellationRequest cancellation = CancellationRequest.builder()
            .order(order)
            .sellerOrder(target)
            .requestedByAuthUserId(customerId)
            .requesterRole("CUSTOMER")
            .scope(request.scope())
            .reasonCode(request.reasonCode())
            .reason(request.reason())
            .status(CancellationStatus.APPROVED)
            .refundAmountPaise(target == null ? order.getGrandTotalPaise() : target.getTotalPaise())
            .decidedBy(customerId)
            .decidedAt(Instant.now())
            .build();
        cancellationRepository.save(cancellation);

        CancellationResponse response = new CancellationResponse(
            cancellation.getPublicId(), cancellation.getStatus(),
            target == null ? null : target.getPublicId(),
            cancellation.getRefundAmountPaise(), "INITIATED");
        return ResponseEntity.accepted().body(new ApiResponse<>(response,
            new ApiResponse.Meta(UUID.randomUUID().toString())));
    }

    @PostMapping("/{orderId}/returns")
    @Transactional
    public ResponseEntity<ApiResponse<ReturnResponse>> requestReturn(
        @PathVariable UUID orderId,
        @Valid @RequestBody ReturnRequest request,
        @AuthenticationPrincipal Jwt jwt
    ) {
        UUID customerId = UUID.fromString(jwt.getSubject());
        Order order = orderRepository.findByPublicId(orderId)
            .filter(item -> item.getCustomerAuthUserId().equals(customerId))
            .orElseThrow(() -> new ResourceNotFoundException("Order not found"));
        OrderItem item = orderItemRepository.findByPublicId(request.orderItemId())
            .filter(item1 -> item1.getOrder().getId().equals(order.getId()))
            .orElseThrow(() -> new ResourceNotFoundException("Order item not found"));
        if (item.getQuantity() < request.quantity()) {
            throw new OrderServiceException(ErrorCode.CHECKOUT_VALIDATION_FAILED,
                "Return quantity exceeds ordered quantity", HttpStatus.UNPROCESSABLE_ENTITY);
        }
        if (returnRepository.existsByOrderItem_IdAndStatusIn(item.getId(),
            List.of(ReturnStatus.REQUESTED, ReturnStatus.APPROVED, ReturnStatus.PICKUP_SCHEDULED))) {
            throw new OrderServiceException(ErrorCode.CONFLICT,
                "A return has already been requested", HttpStatus.CONFLICT);
        }
        if (item.getSellerOrder().getStatus() != SellerOrderStatus.DELIVERED) {
            throw new OrderServiceException(ErrorCode.INVALID_STATE_TRANSITION,
                "Item is not delivered", HttpStatus.CONFLICT);
        }

        com.slicko.order.entity.ReturnRequest entity =
            com.slicko.order.entity.ReturnRequest.builder()
            .order(order)
            .sellerOrder(item.getSellerOrder())
            .orderItem(item)
            .requestedByAuthUserId(customerId)
            .quantity(request.quantity())
            .reasonCode(request.reasonCode())
            .reason(request.reason())
            .status(ReturnStatus.REQUESTED)
            .build();
        returnRepository.save(entity);
        item.setStatus(ItemStatus.RETURN_REQUESTED);
        orderItemRepository.save(item);

        ReturnResponse response = new ReturnResponse(
            entity.getPublicId(), order.getPublicId(), item.getSellerOrder().getPublicId(),
            item.getPublicId(), entity.getQuantity(), entity.getStatus(), null,
            entity.getCreatedAt());
        return ResponseEntity.status(201).body(new ApiResponse<>(response,
            new ApiResponse.Meta(UUID.randomUUID().toString())));
    }
}
