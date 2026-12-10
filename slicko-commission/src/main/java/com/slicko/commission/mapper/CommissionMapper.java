package com.slicko.commission.mapper;

import com.slicko.commission.domain.CommissionAdjustment;
import com.slicko.commission.domain.SellerCommission;
import com.slicko.commission.domain.SellerEarning;
import com.slicko.commission.dto.response.AdjustmentResponse;
import com.slicko.commission.dto.response.CommissionResponse;
import com.slicko.commission.dto.response.LedgerEntryResponse;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class CommissionMapper {

    public CommissionResponse toResponse(SellerCommission c, List<CommissionAdjustment> adjustments) {
        return new CommissionResponse(c.getPublicId(), c.getSellerOrderId(), c.getOrderId(), c.getSellerId(),
            c.getGrossAmountPaise(), c.getSellerOrderTotalPaise(), c.getCommissionRateBps(),
            c.getCommissionAmountPaise(), c.getCurrency(), c.getStatus(), c.getCalculatedAt(),
            c.getReversedAt(), c.getRuleSnapshot(),
            adjustments.stream().map(this::toResponse).toList());
    }

    public AdjustmentResponse toResponse(CommissionAdjustment a) {
        return new AdjustmentResponse(a.getPublicId(), a.getSellerId(), a.getSellerOrderId(), a.getRefundId(),
            a.getAdjustmentType(), a.getAmountPaise(), a.getCurrency(), a.getReason(), a.getStatus(),
            a.getCreatedAt());
    }

    public LedgerEntryResponse toResponse(SellerEarning e) {
        return new LedgerEntryResponse(e.getPublicId(), e.getSellerOrderId(), e.getOrderId(), e.getEntryType(),
            e.getGrossAmountPaise(), e.getCommissionAmountPaise(), e.getAdjustmentAmountPaise(),
            e.getNetAmountPaise(), e.getStatus(), e.getEligibleAt(), e.getCreatedAt());
    }
}
