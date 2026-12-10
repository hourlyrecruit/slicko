package com.slicko.order.controller;

import com.slicko.order.dto.request.SellerStatusRequest;
import com.slicko.order.dto.response.ApiResponse;
import com.slicko.order.dto.response.SellerOrderResponse;
import com.slicko.order.entity.SellerOrder;
import com.slicko.order.enums.SellerOrderStatus;
import com.slicko.order.exception.InvalidTransitionException;
import com.slicko.order.exception.ResourceNotFoundException;
import com.slicko.order.repository.OrderItemRepository;
import com.slicko.order.repository.SellerOrderRepository;
import com.slicko.order.service.OrderStateMachine;
import com.slicko.order.enums.HistorySource;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.*;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.validation.annotation.Validated;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/seller-orders")
@RequiredArgsConstructor
@Validated
public class SellerOrderController {

    private final SellerOrderRepository sellerOrderRepository;
    private final OrderItemRepository orderItemRepository;
    private final OrderStateMachine orderStateMachine;

    @GetMapping
    @Transactional(readOnly = true)
    public ResponseEntity<Page<SellerOrderResponse>> list(
        @RequestParam(required = false) SellerOrderStatus status,
        @RequestParam(defaultValue = "0") @Min(0) int page,
        @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
        @AuthenticationPrincipal Jwt jwt
    ) {
        UUID sellerId = UUID.fromString(jwt.getClaimAsString("sellerId"));
        Pageable pageable = PageRequest.of(page, Math.min(size, 100), Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<SellerOrder> result = status == null
            ? sellerOrderRepository.findBySellerId(sellerId, pageable)
            : sellerOrderRepository.findBySellerIdAndStatus(sellerId, status, pageable);
        return ResponseEntity.ok(result.map(this::toResponse));
    }

    @GetMapping("/{sellerOrderId}")
    @Transactional(readOnly = true)
    public ResponseEntity<ApiResponse<SellerOrderResponse>> detail(
        @PathVariable UUID sellerOrderId,
        @AuthenticationPrincipal Jwt jwt
    ) {
        UUID sellerId = UUID.fromString(jwt.getClaimAsString("sellerId"));
        SellerOrder sellerOrder = sellerOrderRepository.findByPublicIdAndSellerId(sellerOrderId, sellerId)
            .orElseThrow(() -> new ResourceNotFoundException("Seller order not found"));
        return ResponseEntity.ok(new ApiResponse<>(toResponse(sellerOrder),
            new ApiResponse.Meta(UUID.randomUUID().toString())));
    }

    @PatchMapping("/{sellerOrderId}/status")
    @Transactional
    public ResponseEntity<ApiResponse<SellerOrderResponse>> updateStatus(
        @PathVariable UUID sellerOrderId,
        @Valid @RequestBody SellerStatusRequest request,
        @AuthenticationPrincipal Jwt jwt
    ) {
        UUID sellerId = UUID.fromString(jwt.getClaimAsString("sellerId"));
        SellerOrder sellerOrder = sellerOrderRepository.findByPublicIdAndSellerId(sellerOrderId, sellerId)
            .orElseThrow(() -> new ResourceNotFoundException("Seller order not found"));
        UUID actorId = UUID.fromString(jwt.getSubject());
        orderStateMachine.transitionSeller(
            sellerOrder, request.status(), HistorySource.SELLER, actorId, request.note());
        return ResponseEntity.ok(new ApiResponse<>(toResponse(sellerOrder),
            new ApiResponse.Meta(UUID.randomUUID().toString())));
    }

    @PostMapping("/{sellerOrderId}/cancel")
    @Transactional
    public ResponseEntity<Void> cancel(
        @PathVariable UUID sellerOrderId,
        @AuthenticationPrincipal Jwt jwt
    ) {
        UUID sellerId = UUID.fromString(jwt.getClaimAsString("sellerId"));
        SellerOrder sellerOrder = sellerOrderRepository.findByPublicIdAndSellerId(sellerOrderId, sellerId)
            .orElseThrow(() -> new ResourceNotFoundException("Seller order not found"));
        if (sellerOrder.getStatus() != SellerOrderStatus.CONFIRMED
            && sellerOrder.getStatus() != SellerOrderStatus.PROCESSING) {
            throw new InvalidTransitionException("Seller order cannot be cancelled");
        }
        orderStateMachine.cancelSellerBeforePacking(
            sellerOrder, HistorySource.SELLER, UUID.fromString(jwt.getSubject()), "Seller requested cancellation");
        return ResponseEntity.accepted().build();
    }

    private SellerOrderResponse toResponse(SellerOrder sellerOrder) {
        var items = orderItemRepository.findBySellerOrder_Id(sellerOrder.getId()).stream()
            .map(item -> new com.slicko.order.dto.response.OrderDetailResponse.OrderItemResponse(
                item.getPublicId(), item.getSku(), item.getProductNameSnapshot(),
                item.getVariantNameSnapshot(), item.getQuantity(), item.getUnitPricePaise(),
                item.getStatus().name()))
            .toList();
        return new SellerOrderResponse(
            sellerOrder.getPublicId(), sellerOrder.getSellerOrderNumber(),
            sellerOrder.getOrder().getPublicId(), sellerOrder.getSellerId(),
            sellerOrder.getSellerNameSnapshot(), sellerOrder.getFulfilmentType(),
            sellerOrder.getStatus(), sellerOrder.getSubtotalPaise(),
            sellerOrder.getDiscountPaise(), sellerOrder.getTaxPaise(),
            sellerOrder.getShippingPaise(), sellerOrder.getTotalPaise(),
            sellerOrder.getCreatedAt(), items);
    }
}
