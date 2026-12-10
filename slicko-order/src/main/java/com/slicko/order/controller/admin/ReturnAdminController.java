package com.slicko.order.controller.admin;

import com.slicko.order.dto.request.DecisionRequest;
import com.slicko.order.dto.response.ApiResponse;
import com.slicko.order.dto.response.ReturnQueueResponse;
import com.slicko.order.entity.ReturnRequest;
import com.slicko.order.enums.ReturnStatus;
import com.slicko.order.exception.ResourceNotFoundException;
import com.slicko.order.repository.ReturnRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.*;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
@Validated
public class ReturnAdminController {

    private final ReturnRepository returnRepository;

    @GetMapping("/return-requests")
    @Transactional(readOnly = true)
    public ResponseEntity<Page<ReturnQueueResponse>> list(
        @RequestParam(required = false) ReturnStatus status,
        @RequestParam(defaultValue = "0") @Min(0) int page,
        @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size
    ) {
        Pageable pageable = PageRequest.of(page, Math.min(size, 100));
        Page<ReturnRequest> result = status == null
            ? returnRepository.findAll(pageable)
            : returnRepository.findByStatus(status, pageable);
        return ResponseEntity.ok(result.map(this::toResponse));
    }

    @PostMapping("/return-requests/{requestId}/decide")
    @Transactional
    public ResponseEntity<ApiResponse<ReturnQueueResponse>> decide(
        @PathVariable UUID requestId,
        @Valid @RequestBody DecisionRequest request,
        @AuthenticationPrincipal Jwt jwt
    ) {
        ReturnRequest returnRequest = returnRepository.findByPublicId(requestId)
            .orElseThrow(() -> new ResourceNotFoundException("Return request not found"));
        returnRequest.setStatus(request.decision() == DecisionRequest.Decision.APPROVE
            ? ReturnStatus.APPROVED : ReturnStatus.REJECTED);
        returnRequest.setDecidedBy(UUID.fromString(jwt.getSubject()));
        returnRequest.setDecidedAt(Instant.now());
        returnRepository.save(returnRequest);
        return ResponseEntity.ok(new ApiResponse<>(toResponse(returnRequest),
            new ApiResponse.Meta(UUID.randomUUID().toString())));
    }

    private ReturnQueueResponse toResponse(ReturnRequest request) {
        return new ReturnQueueResponse(
            request.getPublicId(),
            request.getOrder().getPublicId(),
            request.getSellerOrder().getPublicId(),
            request.getOrderItem().getPublicId(),
            request.getRequestedByAuthUserId(),
            request.getQuantity(),
            request.getReasonCode(),
            request.getReason(),
            request.getStatus(),
            request.getRefundAmountPaise(),
            request.getCreatedAt(),
            request.getDecidedAt());
    }
}
