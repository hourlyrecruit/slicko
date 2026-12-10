package com.slicko.commission.dto.request;

import com.slicko.commission.domain.enums.CalculationBase;
import com.slicko.commission.domain.enums.RuleScope;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;

/** Create or update a commission rule. A null effectiveFrom means "now". */
public record RuleRequest(
    @NotNull RuleScope scope,
    UUID categoryId,
    UUID sellerId,
    @NotNull @Min(0) @Max(5000) Integer rateBps,
    CalculationBase calculationBase,
    @PositiveOrZero Long minFeePaise,
    @PositiveOrZero Long maxFeePaise,
    Instant effectiveFrom,
    Instant effectiveTo,
    @Size(max = 500) String notes) {
}
