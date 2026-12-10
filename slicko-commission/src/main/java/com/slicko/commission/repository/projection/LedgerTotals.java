package com.slicko.commission.repository.projection;

/**
 * Lifetime totals over a seller's non-reversed ledger lines (F-COM-05).
 * lifetimeGross = SALE lines, lifetimeCommission = COMMISSION lines, adjusted = reversals and adjustments.
 */
public record LedgerTotals(Long lifetimeGrossPaise, Long lifetimeCommissionPaise, Long adjustedPaise) { }
