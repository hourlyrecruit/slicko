package com.slicko.commission.controller.admin;

import com.slicko.commission.client.SellerClient;
import com.slicko.commission.domain.enums.SettlementStatus;
import com.slicko.commission.dto.request.MarkPaidRequest;
import com.slicko.commission.dto.request.SettlementCreateRequest;
import com.slicko.commission.dto.request.SettlementDecisionRequest;
import com.slicko.commission.dto.response.SettlementDetailResponse;
import com.slicko.commission.dto.response.SettlementResponse;
import com.slicko.commission.service.SettlementService;
import com.slicko.commission.util.PageRequests;
import com.slicko.commission.config.Access;
import com.slicko.common.error.ApiResponse;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Endpoints 11 to 17, plus return and fail from the state model (section 10.3). */
@RestController
@RequestMapping("/api/v1/admin/settlements")
@PreAuthorize(Access.SETTLEMENT_MANAGE)
public class SettlementAdminController {

    private static final Logger log = LoggerFactory.getLogger(SettlementAdminController.class);

    private final SettlementService settlements;
    private final SellerClient sellers;

    public SettlementAdminController(SettlementService settlements, SellerClient sellers) {
        this.settlements = settlements;
        this.sellers = sellers;
    }

    @GetMapping
    public ApiResponse<List<SettlementResponse>> list(
            @RequestParam(required = false) UUID sellerId,
            @RequestParam(required = false) SettlementStatus status,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String sort) {
        var pageable = PageRequests.of(page, size, sort, "createdAt",
            Set.of("createdAt", "periodStart", "netPayablePaise"));
        return PageRequests.response(settlements.list(sellerId, status, from, to, pageable));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<SettlementResponse> create(@AuthenticationPrincipal Jwt jwt,
                                                  @Valid @RequestBody SettlementCreateRequest request) {
        sellers.requireSettleable(request.sellerId(), jwt);
        SettlementResponse created = settlements.create(request, actor(jwt));
        log.info("Settlement {} created by {}", created.settlementId(), jwt.getSubject());
        return ApiResponse.of(created);
    }

    @GetMapping("/{settlementId}")
    public ApiResponse<SettlementDetailResponse> detail(@PathVariable UUID settlementId,
                                                        @RequestParam(defaultValue = "0") int page,
                                                        @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.of(settlements.detail(settlementId,
            PageRequests.of(page, size, null, "id", Set.of())));
    }

    @PostMapping("/{settlementId}/submit")
    public ApiResponse<SettlementResponse> submit(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID settlementId) {
        return audited("submitted", jwt, settlements.submit(settlementId, actor(jwt)));
    }

    @PostMapping("/{settlementId}/approve")
    public ApiResponse<SettlementResponse> approve(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID settlementId) {
        return audited("approved", jwt, settlements.approve(settlementId, actor(jwt)));
    }

    @PostMapping("/{settlementId}/mark-paid")
    public ApiResponse<SettlementResponse> markPaid(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID settlementId,
                                                    @Valid @RequestBody MarkPaidRequest request) {
        return audited("marked paid", jwt, settlements.markPaid(settlementId, request));
    }

    @PostMapping("/{settlementId}/cancel")
    public ApiResponse<SettlementResponse> cancel(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID settlementId) {
        return audited("cancelled", jwt, settlements.cancel(settlementId));
    }

    @PostMapping("/{settlementId}/return")
    public ApiResponse<SettlementResponse> returnForChanges(@AuthenticationPrincipal Jwt jwt,
                                                            @PathVariable UUID settlementId) {
        return audited("returned", jwt, settlements.returnForChanges(settlementId));
    }

    @PostMapping("/{settlementId}/fail")
    public ApiResponse<SettlementResponse> fail(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID settlementId,
                                                @Valid @RequestBody SettlementDecisionRequest request) {
        return audited("marked failed", jwt, settlements.markFailed(settlementId, request.reason()));
    }

    private static UUID actor(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }

    private static ApiResponse<SettlementResponse> audited(String action, Jwt jwt, SettlementResponse s) {
        log.info("Settlement {} {} by {}", s.settlementId(), action, jwt.getSubject());
        return ApiResponse.of(s);
    }
}
