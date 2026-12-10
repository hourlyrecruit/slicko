package com.slicko.commission.dto.request;

import jakarta.validation.constraints.Size;

/** Optional note for submit, approve, cancel, return and fail. */
public record SettlementDecisionRequest(@Size(max = 255) String reason) {
}
