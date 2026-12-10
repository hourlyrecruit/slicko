package com.slicko.commission.service;

import com.slicko.commission.domain.SellerCommission;
import com.slicko.commission.domain.enums.CommissionStatus;
import com.slicko.commission.dto.response.CommissionResponse;
import com.slicko.commission.mapper.CommissionMapper;
import com.slicko.commission.repository.CommissionAdjustmentRepository;
import com.slicko.commission.repository.SellerCommissionRepository;
import com.slicko.commission.repository.spec.SellerCommissionSpecs;
import com.slicko.common.error.NotFoundException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Admin oversight and the internal repair lookup (F-COM-08, endpoints 8, 9 and 18). */
@Service
@Transactional(readOnly = true)
public class CommissionQueryService {

    private final SellerCommissionRepository commissions;
    private final CommissionAdjustmentRepository adjustments;
    private final CommissionMapper mapper;

    public CommissionQueryService(SellerCommissionRepository commissions,
                                  CommissionAdjustmentRepository adjustments, CommissionMapper mapper) {
        this.commissions = commissions;
        this.adjustments = adjustments;
        this.mapper = mapper;
    }

    public Page<CommissionResponse> list(UUID sellerId, CommissionStatus status, Instant from, Instant to,
                                         Pageable pageable) {
        return commissions.findAll(SellerCommissionSpecs.filter(sellerId, status, from, to), pageable)
            .map(c -> mapper.toResponse(c, List.of()));
    }

    public CommissionResponse bySellerOrder(UUID sellerOrderId) {
        SellerCommission c = commissions.findBySellerOrderId(sellerOrderId)
            .orElseThrow(() -> new NotFoundException("Commission not found"));
        return mapper.toResponse(c, adjustments.findBySellerOrderIdOrderByIdAsc(sellerOrderId));
    }
}
