package com.slicko.order.controller.admin;

import com.slicko.order.dto.response.ApiResponse;
import com.slicko.order.dto.response.OrderDetailResponse;
import com.slicko.order.dto.response.OrderSummaryResponse;
import com.slicko.order.entity.Order;
import com.slicko.order.enums.OrderStatus;
import com.slicko.order.exception.ResourceNotFoundException;
import com.slicko.order.repository.OrderRepository;
import com.slicko.order.service.OrderViewMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.*;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
@Validated
public class OrderAdminController {

    private final OrderRepository orderRepository;
    private final OrderViewMapper orderViewMapper;

    @GetMapping("/orders")
    public ResponseEntity<Page<OrderSummaryResponse>> list(
        @RequestParam(required = false) OrderStatus status,
        @RequestParam(defaultValue = "0") @Min(0) int page,
        @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size
    ) {
        Pageable pageable = PageRequest.of(page, Math.min(size, 100), Sort.by(Sort.Direction.DESC, "placedAt"));
        Page<Order> orders = status == null
            ? orderRepository.findAll(pageable)
            : orderRepository.findByStatus(status, pageable);
        return ResponseEntity.ok(orders.map(order ->
            new OrderSummaryResponse(order.getPublicId(), order.getOrderNumber(), order.getStatus(),
                order.getGrandTotalPaise(), order.getCurrency(), order.getPlacedAt())));
    }

    @GetMapping("/orders/{orderId}")
    @Transactional(readOnly = true)
    public ResponseEntity<ApiResponse<OrderDetailResponse>> detail(@PathVariable UUID orderId) {
        Order order = orderRepository.findByPublicId(orderId)
            .orElseThrow(() -> new ResourceNotFoundException("Order not found"));
        return ResponseEntity.ok(new ApiResponse<>(orderViewMapper.toDetail(order),
            new ApiResponse.Meta(UUID.randomUUID().toString())));
    }
}
