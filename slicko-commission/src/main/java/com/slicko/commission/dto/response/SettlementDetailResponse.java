package com.slicko.commission.dto.response;

import java.util.List;

/** One page of a batch's ledger lines together with the batch itself. */
public record SettlementDetailResponse(SettlementResponse settlement, List<LedgerEntryResponse> items,
                                       int page, int size, long totalElements, int totalPages) {
}
