package com.slicko.commission.mapper;

import com.slicko.commission.domain.Settlement;
import com.slicko.commission.dto.response.SettlementResponse;
import org.springframework.stereotype.Component;

@Component
public class SettlementMapper {
    public SettlementResponse toResponse(Settlement s, long itemCount) {
        return new SettlementResponse(s.getPublicId(), s.getSettlementNumber(), s.getSellerId(),
            s.getPeriodStart(), s.getPeriodEnd(), s.getStatus(), s.getGrossAmountPaise(),
            s.getCommissionAmountPaise(), s.getAdjustmentAmountPaise(), s.getNetPayablePaise(),
            s.getCurrency(), itemCount, s.getPaidAt(), s.getPaymentReference());
    }
}
