package com.slicko.commission.controller;

import com.slicko.commission.client.SellerClient;
import com.slicko.commission.domain.enums.EarningEntryType;
import com.slicko.commission.dto.response.EarningsSummaryResponse;
import com.slicko.commission.dto.response.LedgerEntryResponse;
import com.slicko.commission.service.EarningsQueryService;
import com.slicko.commission.util.PageRequests;
import com.slicko.commission.config.Access;
import com.slicko.common.error.ApiResponse;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Endpoints 1 and 2. */
@RestController
@RequestMapping("/api/v1/commissions/me")
@PreAuthorize(Access.SELLER)
public class SellerEarningsController {

    private final EarningsQueryService earnings;
    private final SellerClient sellers;

    public SellerEarningsController(EarningsQueryService earnings, SellerClient sellers) {
        this.earnings = earnings;
        this.sellers = sellers;
    }

    @GetMapping
    public ApiResponse<EarningsSummaryResponse> summary(@AuthenticationPrincipal Jwt jwt) {
        return ApiResponse.of(earnings.summary(sellers.sellerIdFor(jwt)));
    }

    @GetMapping("/entries")
    public ApiResponse<List<LedgerEntryResponse>> entries(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) EarningEntryType type,
            @RequestParam(required = false) UUID settlementId,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String sort) {
        var pageable = PageRequests.of(page, size, sort, "createdAt", Set.of("createdAt", "netAmountPaise"));
        return PageRequests.response(
            earnings.entries(sellers.sellerIdFor(jwt), type, settlementId, from, to, pageable));
    }
}
