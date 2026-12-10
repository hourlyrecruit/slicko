package com.slicko.commission.repository.projection;

import com.slicko.commission.domain.enums.EarningStatus;

/** Sum of ledger net amounts for one status. Used by the seller earnings summary. */
public record StatusTotal(EarningStatus status, Long totalPaise) { }
