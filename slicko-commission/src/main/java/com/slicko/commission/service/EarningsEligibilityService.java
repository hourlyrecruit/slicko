package com.slicko.commission.service;

import com.slicko.commission.domain.enums.EarningStatus;
import com.slicko.commission.repository.SellerCommissionRepository;
import com.slicko.commission.repository.SellerEarningRepository;
import com.slicko.common.error.NotFoundException;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** F-COM-03. Hold period is PD-09; zero for now, so lines are payable on delivery. */
@Service
public class EarningsEligibilityService {

    private final SellerCommissionRepository commissions;
    private final SellerEarningRepository earnings;

    public EarningsEligibilityService(SellerCommissionRepository commissions, SellerEarningRepository earnings) {
        this.commissions = commissions;
        this.earnings = earnings;
    }

    @Transactional
    public void markDelivered(UUID sellerOrderId, Instant deliveredAt) {
        // Delivery can overtake confirmation (different topics): fail so the consumer retries.
        commissions.lockBySellerOrderId(sellerOrderId)
            .orElseThrow(() -> new NotFoundException("No commission yet for seller order " + sellerOrderId));
        earnings.findBySellerOrderIdAndStatus(sellerOrderId, EarningStatus.PENDING)
            .forEach(e -> e.markEligible(deliveredAt));
    }
}
