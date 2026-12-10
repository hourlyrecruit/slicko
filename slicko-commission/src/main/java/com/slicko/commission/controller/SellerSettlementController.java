package com.slicko.commission.controller;

import com.slicko.commission.client.SellerClient;
import com.slicko.commission.dto.response.SettlementResponse;
import com.slicko.commission.service.SettlementService;
import com.slicko.commission.util.PageRequests;
import com.slicko.commission.config.Access;
import com.slicko.common.error.ApiResponse;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Set;

/** Endpoint 3. */
@RestController
@RequestMapping("/api/v1/settlements/me")
@PreAuthorize(Access.SELLER)
public class SellerSettlementController {

    private final SettlementService settlements;
    private final SellerClient sellers;

    public SellerSettlementController(SettlementService settlements, SellerClient sellers) {
        this.settlements = settlements;
        this.sellers = sellers;
    }

    @GetMapping
    public ApiResponse<List<SettlementResponse>> history(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String sort) {
        var pageable = PageRequests.of(page, size, sort, "createdAt", Set.of("createdAt", "periodStart"));
        return PageRequests.response(settlements.listForSeller(sellers.sellerIdFor(jwt), pageable));
    }
}
