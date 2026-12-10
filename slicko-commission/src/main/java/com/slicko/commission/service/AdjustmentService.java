package com.slicko.commission.service;

import com.slicko.commission.domain.CommissionAdjustment;
import com.slicko.commission.domain.SellerCommission;
import com.slicko.commission.domain.SellerEarning;
import com.slicko.commission.domain.enums.AdjustmentType;
import com.slicko.commission.domain.enums.EarningEntryType;
import com.slicko.commission.domain.enums.EarningStatus;
import com.slicko.commission.domain.enums.ReferenceType;
import com.slicko.commission.dto.event.OrderCancelledPayload;
import com.slicko.commission.dto.event.RefundCompletedPayload;
import com.slicko.commission.dto.request.AdjustmentRequest;
import com.slicko.commission.dto.response.AdjustmentResponse;
import com.slicko.commission.mapper.CommissionMapper;
import com.slicko.commission.messaging.producer.CommissionEventPublisher;
import com.slicko.commission.repository.CommissionAdjustmentRepository;
import com.slicko.commission.repository.SellerCommissionRepository;
import com.slicko.commission.repository.SellerEarningRepository;
import com.slicko.common.error.BusinessRuleException;
import com.slicko.common.error.NotFoundException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * F-COM-04 reversals and manual adjustments. The commission row is locked first, and every reversal is capped
 * at what is still left, so a cancellation followed by its own refund cannot take the money back twice.
 */
@Service
@Transactional
public class AdjustmentService {

    private final SellerCommissionRepository commissions;
    private final SellerEarningRepository earnings;
    private final CommissionAdjustmentRepository adjustments;
    private final CommissionEventPublisher events;
    private final CommissionMapper mapper;

    public AdjustmentService(SellerCommissionRepository commissions, SellerEarningRepository earnings,
                             CommissionAdjustmentRepository adjustments, CommissionEventPublisher events,
                             CommissionMapper mapper) {
        this.commissions = commissions;
        this.earnings = earnings;
        this.adjustments = adjustments;
        this.events = events;
        this.mapper = mapper;
    }

    public void applyRefund(RefundCompletedPayload refund) {
        if (refund.amountPaise() <= 0) throw new BusinessRuleException("Refund amount must be positive");
        // Unknown seller order: throw, so the event ends in the dead-letter topic and is not lost.
        SellerCommission commission = lock(refund.sellerOrderId());
        if (!commission.getCurrency().equals(refund.currency())) {
            throw new BusinessRuleException("Refund currency does not match the commission");
        }
        reverse(commission, refund.amountPaise(), EarningEntryType.REFUND_REVERSAL, AdjustmentType.REFUND,
            ReferenceType.REFUND, refund.refundId(), refund.refundId(), "Refund completed");
    }

    /** An order cancelled before confirmation has no commission, which is normal. */
    public void applyCancellation(OrderCancelledPayload cancelled) {
        List<UUID> sellerOrderIds = cancelled.sellerOrderId() != null
            ? List.of(cancelled.sellerOrderId())
            : commissions.findByOrderId(cancelled.orderId()).stream()
            .map(SellerCommission::getSellerOrderId).sorted().toList();

        for (UUID sellerOrderId : sellerOrderIds) {
            commissions.lockBySellerOrderId(sellerOrderId).ifPresent(c -> reverse(c,
                c.getSellerOrderTotalPaise(), EarningEntryType.CANCELLATION_REVERSAL,
                AdjustmentType.CANCELLATION, ReferenceType.CANCELLATION, sellerOrderId, null,
                "Order cancelled"));
        }
    }

    public AdjustmentResponse createManual(AdjustmentRequest req, UUID adminId) {
        if (req.adjustmentType() != AdjustmentType.MANUAL && req.adjustmentType() != AdjustmentType.GOODWILL) {
            throw new BusinessRuleException("Only MANUAL or GOODWILL adjustments can be created by hand");
        }
        SellerCommission c = lock(req.sellerOrderId());
        long remaining = c.getGrossAmountPaise() - reversedGross(c.getSellerOrderId());
        long amount = req.amountPaise();
        if (amount == 0 || amount > remaining || amount < -remaining) {
            throw new BusinessRuleException("amountPaise must be non-zero and within " + remaining + " paise");
        }
        CommissionAdjustment adjustment = adjustments.save(CommissionAdjustment.applied(c.getSellerId(),
            c.getSellerOrderId(), null, req.adjustmentType(), amount, c.getCurrency(), req.reason(),
            adminId, Instant.now()));
        post(SellerEarning.adjustment(c.getSellerId(), c.getSellerOrderId(), c.getOrderId(), amount,
            c.getCurrency(), adjustment.getPublicId()));
        events.commissionAdjusted(c.getSellerId(), c.getSellerOrderId(), amount, req.adjustmentType().name());
        return mapper.toResponse(adjustment);
    }

    private void reverse(SellerCommission c, long returnedPaise, EarningEntryType entryType, AdjustmentType type,
                         ReferenceType referenceType, UUID referenceId, UUID refundId, String reason) {
        UUID sellerOrderId = c.getSellerOrderId();
        if (earnings.existsBySellerOrderIdAndEntryTypeAndReferenceId(sellerOrderId, entryType, referenceId)) {
            return;                                                             // duplicate event
        }
        long commissionReversed = adjustments.sumCommissionReversed(sellerOrderId);
        long grossLeft = c.getGrossAmountPaise() - reversedGross(sellerOrderId);
        if (grossLeft <= 0) return;                                             // already fully reversed

        long total = c.getSellerOrderTotalPaise();
        long returned = Math.min(returnedPaise, total);
        long grossShare = Math.min(grossLeft, MoneyMath.proportion(c.getGrossAmountPaise(), returned, total));
        // Absorb the rounding remainder left by earlier partial refunds (at most 1 paisa each).
        if (grossLeft - grossShare <= adjustments.findBySellerOrderIdOrderByIdAsc(sellerOrderId).size()) {
            grossShare = grossLeft;
        }
        boolean full = grossShare == grossLeft;
        long commissionLeft = c.getCommissionAmountPaise() - commissionReversed;
        long commissionShare = full ? commissionLeft : Math.min(Math.min(commissionLeft, grossShare),
            MoneyMath.proportion(c.getCommissionAmountPaise(), returned, total));
        long payableReduction = Math.max(0, grossShare - commissionShare);

        if (commissionShare > 0) {                                              // zero rows are not allowed
            adjustments.save(CommissionAdjustment.applied(c.getSellerId(), sellerOrderId, refundId, type,
                -commissionShare, c.getCurrency(), reason, null, Instant.now()));
        }
        post(SellerEarning.reversal(entryType, c.getSellerId(), sellerOrderId, c.getOrderId(), payableReduction,
            c.getCurrency(), referenceType, referenceId));

        if (full) c.markReversed(Instant.now());
        else c.markAdjusted();
        events.commissionAdjusted(c.getSellerId(), sellerOrderId, -payableReduction, type.name());
    }

    /** A line posted after delivery must be eligible at once, or it would never reach a settlement. */
    private void post(SellerEarning line) {
        boolean delivered = earnings.findBySellerOrderIdOrderByIdAsc(line.getSellerOrderId()).stream()
            .anyMatch(e -> e.getEntryType() == EarningEntryType.SALE
                && (e.getStatus() == EarningStatus.ELIGIBLE || e.getStatus() == EarningStatus.SETTLED));
        if (delivered) line.markEligible(Instant.now());
        earnings.save(line);
    }

    private long reversedGross(UUID sellerOrderId) {
        return earnings.sumReversedPayable(sellerOrderId) + adjustments.sumCommissionReversed(sellerOrderId);
    }

    private SellerCommission lock(UUID sellerOrderId) {
        return commissions.lockBySellerOrderId(sellerOrderId)
            .orElseThrow(() -> new NotFoundException("No commission for seller order " + sellerOrderId));
    }
}
