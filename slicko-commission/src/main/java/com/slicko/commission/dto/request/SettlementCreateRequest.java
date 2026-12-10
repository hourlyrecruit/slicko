package com.slicko.commission.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.UUID;

public record SettlementCreateRequest(
    @NotNull UUID sellerId,
    @NotNull LocalDate periodStart,
    @NotNull LocalDate periodEnd,
    @Size(max = 500) String notes) {
}
