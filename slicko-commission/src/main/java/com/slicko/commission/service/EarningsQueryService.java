package com.slicko.commission.service;

import com.slicko.commission.domain.enums.EarningEntryType;
import com.slicko.commission.domain.enums.EarningStatus;
import com.slicko.commission.dto.response.EarningsSummaryResponse;
import com.slicko.commission.dto.response.LedgerEntryResponse;
import com.slicko.commission.mapper.CommissionMapper;
import com.slicko.commission.repository.SellerEarningRepository;
import com.slicko.commission.repository.projection.LedgerTotals;
import com.slicko.commission.repository.projection.StatusTotal;
import com.slicko.commission.repository.spec.SellerEarningSpecs;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Seller views (F-COM-05). sellerId must come from the token, never from the request. */
@Service
@Transactional(readOnly = true)
public class EarningsQueryService {

    private final SellerEarningRepository earnings;
    private final CommissionMapper mapper;

    public EarningsQueryService(SellerEarningRepository earnings, CommissionMapper mapper) {
        this.earnings = earnings;
        this.mapper = mapper;
    }

    public EarningsSummaryResponse summary(UUID sellerId) {
        var byStatus = earnings.sumNetByStatus(sellerId);
        LedgerTotals totals = earnings.totalsFor(sellerId);
        return new EarningsSummaryResponse(sellerId, "INR",
            total(byStatus, EarningStatus.PENDING),
            total(byStatus, EarningStatus.ELIGIBLE),
            total(byStatus, EarningStatus.SETTLED),
            totals.adjustedPaise(), totals.lifetimeGrossPaise(), totals.lifetimeCommissionPaise(),
            null);                                  // settlement cadence is undecided (PD-09)
    }

    public Page<LedgerEntryResponse> entries(UUID sellerId, EarningEntryType type, UUID settlementId,
                                             Instant from, Instant to, Pageable pageable) {
        return earnings.findAll(SellerEarningSpecs.forSeller(sellerId, type, settlementId, from, to), pageable)
            .map(mapper::toResponse);
    }

    private static long total(java.util.List<StatusTotal> totals, EarningStatus status) {
        return totals.stream().filter(t -> t.status() == status).mapToLong(StatusTotal::totalPaise).sum();
    }
}
