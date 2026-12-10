package com.slicko.order.controller.admin;

import com.slicko.order.dto.request.DecisionRequest;
import com.slicko.order.dto.response.ApiResponse;
import com.slicko.order.dto.response.CancellationQueueResponse;
import com.slicko.order.entity.CancellationRequest;
import com.slicko.order.enums.CancellationStatus;
import com.slicko.order.exception.ResourceNotFoundException;
import com.slicko.order.repository.CancellationRepository;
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
public class CancellationAdminController {

    private final CancellationRepository cancellationRepository;

    @GetMapping("/cancellation-requests")
    @Transactional(readOnly = true)
    public ResponseEntity<Page<CancellationQueueResponse>> list(
        @RequestParam(required = false) CancellationStatus status,
        @RequestParam(defaultValue = "0") @Min(0) int page,
        @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size
    ) {
        Pageable pageable = PageRequest.of(page, Math.min(size, 100));
        Page<CancellationRequest> result = status == null
            ? cancellationRepository.findAll(pageable)
            : cancellationRepository.findByStatus(status, pageable);
        return ResponseEntity.ok(result.map(this::toResponse));
    }

    @PostMapping("/cancellation-requests/{requestId}/decide")
    @Transactional
    public ResponseEntity<ApiResponse<CancellationQueueResponse>> decide(
        @PathVariable UUID requestId,
        @Valid @RequestBody DecisionRequest request,
        @AuthenticationPrincipal Jwt jwt
    ) {
        CancellationRequest cancellation = cancellationRepository.findByPublicId(requestId)
            .orElseThrow(() -> new ResourceNotFoundException("Cancellation request not found"));
        cancellation.setStatus(request.decision() == DecisionRequest.Decision.APPROVE
            ? CancellationStatus.APPROVED : CancellationStatus.REJECTED);
        cancellation.setDecidedBy(UUID.fromString(jwt.getSubject()));
        cancellation.setDecidedAt(Instant.now());
        cancellation.setDecisionNote(request.decisionNote());
        cancellationRepository.save(cancellation);
        return ResponseEntity.ok(new ApiResponse<>(toResponse(cancellation),
            new ApiResponse.Meta(UUID.randomUUID().toString())));
    }

    private CancellationQueueResponse toResponse(CancellationRequest cancellation) {
        return new CancellationQueueResponse(
            cancellation.getPublicId(),
            cancellation.getOrder().getPublicId(),
            cancellation.getSellerOrder() == null ? null : cancellation.getSellerOrder().getPublicId(),
            cancellation.getRequestedByAuthUserId(),
            cancellation.getRequesterRole(),
            cancellation.getScope(),
            cancellation.getReasonCode(),
            cancellation.getReason(),
            cancellation.getStatus(),
            cancellation.getRefundAmountPaise(),
            cancellation.getCreatedAt(),
            cancellation.getDecidedAt());
    }
}
