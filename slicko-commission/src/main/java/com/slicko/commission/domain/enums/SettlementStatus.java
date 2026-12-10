package com.slicko.commission.domain.enums;

/**
 * Settlement batch lifecycle (commission-service.md section 10.3).
 *
 * <pre>
 * DRAFT -> PENDING_REVIEW -> APPROVED -> PAID
 *   |            |  \           |  \
 *   |            |   +-> DRAFT  |   +-> FAILED -> APPROVED (retry)
 *   +-> CANCELLED <--------------+---------------+
 * </pre>
 *
 * Two edges go beyond the diagram and are marked Proposed: APPROVED -> CANCELLED and FAILED -> CANCELLED.
 * Section 10.4 says an approved settlement "remains payable unless finance cancels it", and without the
 * second edge a failed transfer could never release its ledger entries.
 */
public enum SettlementStatus {
    DRAFT, PENDING_REVIEW, APPROVED, PAID, FAILED, CANCELLED;

    public boolean canTransitionTo(SettlementStatus target) {
        return switch (this) {
            case DRAFT          -> target == PENDING_REVIEW || target == CANCELLED;
            case PENDING_REVIEW -> target == APPROVED || target == DRAFT || target == CANCELLED;
            case APPROVED       -> target == PAID || target == FAILED || target == CANCELLED;
            case FAILED         -> target == APPROVED || target == CANCELLED;
            case PAID, CANCELLED -> false;
        };
    }

    /** PAID and CANCELLED are final. */
    public boolean isTerminal() { return this == PAID || this == CANCELLED; }

    /** While true, the batch still owns its ledger entries (they cannot join another batch). */
    public boolean holdsEarnings() { return this != CANCELLED; }
}
