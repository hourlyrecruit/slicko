package com.slicko.commission.mapper;

import com.slicko.commission.domain.CommissionRule;
import com.slicko.commission.dto.response.RuleResponse;
import org.springframework.stereotype.Component;

@Component
public class RuleMapper {
    public RuleResponse toResponse(CommissionRule r) {
        return new RuleResponse(r.getPublicId(), r.getScope(), r.getCategoryId(), r.getSellerId(),
            r.getRateBps(), r.getCalculationBase(), r.getMinFeePaise(), r.getMaxFeePaise(),
            r.getEffectiveFrom(), r.getEffectiveTo(), r.getStatus(), r.getNotes());
    }
}
