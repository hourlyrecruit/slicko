package com.slicko.commission.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;
import java.time.Instant;

public record MarkPaidRequest(
    @NotNull @PastOrPresent Instant paidAt,
    @NotBlank @Size(min = 6, max = 64) String paymentReference,
    @Size(max = 500) String notes) {
}
