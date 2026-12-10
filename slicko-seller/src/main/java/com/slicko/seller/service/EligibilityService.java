package com.slicko.seller.service;

import com.slicko.seller.dto.response.EligibilityResponse;
import com.slicko.seller.entity.Seller;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Answers "may this seller sell right now?" (F-SELLER-11). */
@Service
public class EligibilityService {

    private final SellerLookup sellerLookup;

    public EligibilityService(SellerLookup sellerLookup) {
        this.sellerLookup = sellerLookup;
    }

    @Transactional(readOnly = true)
    public EligibilityResponse bySellerId(UUID sellerPublicId) {
        return toResponse(sellerLookup.requireByPublicId(sellerPublicId));
    }

    /** Unknown user never fails: login must still work. */
    @Transactional(readOnly = true)
    public EligibilityResponse byAuthUserId(UUID authUserId) {
        Optional<Seller> seller = sellerLookup.findOptionalByAuthUser(authUserId);
        return seller.map(EligibilityService::toResponse)
                .orElseGet(() -> new EligibilityResponse(null, "NONE", false, null,
                        List.of("SELLER_NOT_FOUND")));
    }

    @Transactional(readOnly = true)
    public List<EligibilityResponse> bulk(List<UUID> sellerIds) {
        List<EligibilityResponse> results = new ArrayList<>(sellerIds.size());
        for (UUID id : sellerIds) {
            results.add(sellerLookup.findOptionalByPublicId(id)
                    .map(EligibilityService::toResponse)
                    .orElseGet(() -> unknown(id)));
        }
        return results;
    }

    static EligibilityResponse toResponse(Seller seller) {
        boolean eligible = SellerStatusPolicy.isEligible(seller.getStatus());
        List<String> reasons = eligible ? List.of() : List.of("SELLER_" + seller.getStatus().name());
        return new EligibilityResponse(seller.getPublicId(), seller.getStatus().name(), eligible,
                seller.getFulfilmentType(), reasons);
    }

    private static EligibilityResponse unknown(UUID sellerId) {
        return new EligibilityResponse(sellerId, "NONE", false, null, List.of("SELLER_NOT_FOUND"));
    }
}
