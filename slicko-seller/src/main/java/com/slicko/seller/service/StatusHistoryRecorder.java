package com.slicko.seller.service;

import com.slicko.common.error.CorrelationIdFilter;
import com.slicko.seller.entity.Seller;
import com.slicko.seller.entity.SellerStatusHistory;
import com.slicko.seller.enums.SellerStatus;
import com.slicko.seller.repository.SellerStatusHistoryRepository;
import com.slicko.seller.util.Actors;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;

/** Writes one audit row for every seller status change. */
@Component
public class StatusHistoryRecorder {

    private final SellerStatusHistoryRepository historyRepository;

    public StatusHistoryRecorder(SellerStatusHistoryRepository historyRepository) {
        this.historyRepository = historyRepository;
    }

    public void record(Seller seller, SellerStatus from, SellerStatus to, String reasonCode,
                       String reason, Actors actor) {
        SellerStatusHistory row = new SellerStatusHistory();
        row.setSeller(seller);
        row.setFromStatus(from);
        row.setToStatus(to);
        row.setReasonCode(reasonCode);
        row.setReason(reason);
        row.setActorAuthUserId(actor == null ? null : actor.authUserId());
        row.setActorRole(actor == null ? null : actor.role());
        row.setCorrelationId(MDC.get(CorrelationIdFilter.MDC_KEY));
        historyRepository.save(row);
    }
}
