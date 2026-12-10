package com.slicko.commission.service;

import com.slicko.commission.domain.SellerEarning;
import com.slicko.commission.domain.Settlement;
import com.slicko.commission.domain.SettlementItem;
import com.slicko.commission.domain.enums.SettlementStatus;
import com.slicko.commission.dto.request.MarkPaidRequest;
import com.slicko.commission.dto.request.SettlementCreateRequest;
import com.slicko.commission.dto.response.SettlementDetailResponse;
import com.slicko.commission.dto.response.SettlementResponse;
import com.slicko.commission.mapper.CommissionMapper;
import com.slicko.commission.mapper.SettlementMapper;
import com.slicko.commission.messaging.producer.CommissionEventPublisher;
import com.slicko.commission.repository.SellerEarningRepository;
import com.slicko.commission.repository.SettlementItemRepository;
import com.slicko.commission.repository.SettlementRepository;
import com.slicko.commission.repository.spec.SettlementSpecs;
import com.slicko.common.error.BusinessRuleException;
import com.slicko.common.error.ErrorCode;
import com.slicko.common.error.NotFoundException;
import com.slicko.common.error.SlickoException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** F-COM-06 and F-COM-07 (endpoints 3 and 11-17). The system records payments; it never moves money. */
@Service
@Transactional
public class SettlementService {

    private final SettlementRepository settlements;
    private final SettlementItemRepository items;
    private final SellerEarningRepository earnings;
    private final CommissionEventPublisher events;
    private final SettlementMapper mapper;
    private final CommissionMapper commissionMapper;

    public SettlementService(SettlementRepository settlements, SettlementItemRepository items,
                             SellerEarningRepository earnings, CommissionEventPublisher events,
                             SettlementMapper mapper, CommissionMapper commissionMapper) {
        this.settlements = settlements;
        this.items = items;
        this.earnings = earnings;
        this.events = events;
        this.mapper = mapper;
        this.commissionMapper = commissionMapper;
    }

    public SettlementResponse create(SettlementCreateRequest req, UUID adminId) {
        if (req.periodEnd().isBefore(req.periodStart())) {
            throw new BusinessRuleException("periodEnd must not be before periodStart");
        }
        List<SellerEarning> lines = earnings.lockSettleable(req.sellerId(),
            startOfDay(req.periodStart()), startOfDay(req.periodEnd().plusDays(1)));

        long gross = lines.stream().mapToLong(SellerEarning::getGrossAmountPaise).sum();
        long commission = lines.stream().mapToLong(SellerEarning::getCommissionAmountPaise).sum();
        long adjustment = lines.stream().mapToLong(SellerEarning::getAdjustmentAmountPaise).sum();
        if (lines.isEmpty() || gross - commission + adjustment <= 0) {
            throw new BusinessRuleException("NOTHING_TO_SETTLE: no positive payable in this period");
        }

        String number = "STL-%d-%06d".formatted(LocalDate.now(ZoneOffset.UTC).getYear(),
            settlements.nextSettlementSequence());
        Settlement settlement = Settlement.draft(number, req.sellerId(), req.periodStart(), req.periodEnd(),
            gross, commission, adjustment, "INR", adminId, req.notes());
        lines.forEach(settlement::addItem);
        settlements.save(settlement);

        events.settlementCreated(settlement);
        return mapper.toResponse(settlement, lines.size());
    }

    @Transactional(readOnly = true)
    public Page<SettlementResponse> list(UUID sellerId, SettlementStatus status, Instant from, Instant to,
                                         Pageable pageable) {
        return settlements.findAll(SettlementSpecs.filter(sellerId, status, from, to), pageable)
            .map(this::response);
    }

    /** Seller history. sellerId must come from the token, never from the request. DRAFT is hidden. */
    @Transactional(readOnly = true)
    public Page<SettlementResponse> listForSeller(UUID sellerId, Pageable pageable) {
        return settlements.findBySellerIdAndStatusIn(sellerId,
            EnumSet.complementOf(EnumSet.of(SettlementStatus.DRAFT)), pageable).map(this::response);
    }

    @Transactional(readOnly = true)
    public SettlementDetailResponse detail(UUID settlementId, Pageable pageable) {
        Settlement settlement = settlements.findByPublicId(settlementId).orElseThrow(SettlementService::notFound);
        Page<SettlementItem> page = items.findBySettlementPublicId(settlementId, pageable);
        return new SettlementDetailResponse(response(settlement),
            page.getContent().stream().map(i -> commissionMapper.toResponse(i.getSellerEarning())).toList(),
            page.getNumber(), page.getSize(), page.getTotalElements(), page.getTotalPages());
    }

    public SettlementResponse submit(UUID settlementId, UUID adminId) {
        Settlement s = require(settlementId);
        s.submit(adminId);
        return response(s);
    }

    public SettlementResponse approve(UUID settlementId, UUID adminId) {
        Settlement s = require(settlementId);
        if (adminId.equals(s.getCreatedBy())) {
            throw new SlickoException(ErrorCode.FORBIDDEN, "The creator of a settlement cannot approve it");
        }
        s.approve(adminId);
        return response(s);
    }

    public SettlementResponse markPaid(UUID settlementId, MarkPaidRequest req) {
        Settlement s = require(settlementId);
        s.markPaid(req.paidAt(), req.paymentReference(), req.notes());
        events.settlementPaid(s);
        return response(s);
    }

    public SettlementResponse cancel(UUID settlementId) {
        Settlement s = require(settlementId);
        s.cancel();
        return response(s, 0);
    }

    /** In the state model but not in the endpoint list yet. */
    public SettlementResponse returnForChanges(UUID settlementId) {
        Settlement s = require(settlementId);
        s.returnForChanges();
        return response(s);
    }

    /** In the state model but not in the endpoint list yet. */
    public SettlementResponse markFailed(UUID settlementId, String reason) {
        Settlement s = require(settlementId);
        s.markFailed(reason);
        return response(s);
    }

    private SettlementResponse response(Settlement s) {
        return response(s, items.countBySettlementPublicId(s.getPublicId()));
    }

    private SettlementResponse response(Settlement s, long itemCount) {
        return mapper.toResponse(s, itemCount);
    }

    private Settlement require(UUID settlementId) {
        return settlements.findDetailedByPublicId(settlementId).orElseThrow(SettlementService::notFound);
    }

    private static NotFoundException notFound() {
        return new NotFoundException("Settlement not found");
    }

    private static Instant startOfDay(LocalDate date) {
        return date.atStartOfDay(ZoneOffset.UTC).toInstant();
    }
}
