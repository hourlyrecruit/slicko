package com.slicko.commission.domain.enums;

/** Payability of a ledger entry: PENDING (not delivered) -> ELIGIBLE -> SETTLED, or REVERSED (voided). */
public enum EarningStatus { PENDING, ELIGIBLE, SETTLED, REVERSED }
