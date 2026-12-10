package com.slicko.commission.dto.response;

import java.util.UUID;

public record EarningsSummaryResponse(UUID sellerId, String currency, long pendingPaise, long eligiblePaise,
                                      long settledPaise, long adjustedPaise, long lifetimeGrossPaise,
                                      long lifetimeCommissionPaise, Object nextSettlement) {
}
