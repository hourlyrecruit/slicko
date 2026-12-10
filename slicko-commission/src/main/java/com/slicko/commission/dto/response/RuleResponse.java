package com.slicko.commission.dto.response;

import com.slicko.commission.domain.enums.CalculationBase;
import com.slicko.commission.domain.enums.RuleScope;
import com.slicko.commission.domain.enums.RuleStatus;
import java.time.Instant;
import java.util.UUID;

public record RuleResponse(UUID ruleId, RuleScope scope, UUID categoryId, UUID sellerId, int rateBps,
                           CalculationBase calculationBase, Long minFeePaise, Long maxFeePaise,
                           Instant effectiveFrom, Instant effectiveTo, RuleStatus status, String notes) {
}
