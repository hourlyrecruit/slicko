package com.slicko.commission.messaging.producer;

import com.slicko.commission.domain.SellerCommission;
import com.slicko.commission.domain.Settlement;
import com.slicko.commission.messaging.outbox.OutboxEvent;
import com.slicko.commission.messaging.outbox.OutboxRepository;
import com.slicko.common.event.EventEnvelope;
import com.slicko.common.event.EventTypes;
import com.slicko.common.event.Topics;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/** Writes commission events to the outbox, only inside the caller's transaction. Key = sellerId. */
@Component
@Transactional(propagation = Propagation.MANDATORY)
public class CommissionEventPublisher {

    private static final String PRODUCER = "commission-service";

    private final OutboxRepository outbox;
    private final ObjectMapper objectMapper;

    public CommissionEventPublisher(OutboxRepository outbox, ObjectMapper objectMapper) {
        this.outbox = outbox;
        this.objectMapper = objectMapper;
    }

    public void commissionCalculated(SellerCommission c) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("sellerOrderId", c.getSellerOrderId());
        p.put("sellerId", c.getSellerId());
        p.put("grossAmountPaise", c.getGrossAmountPaise());
        p.put("commissionAmountPaise", c.getCommissionAmountPaise());
        p.put("rateBps", c.getCommissionRateBps());
        p.put("currency", c.getCurrency());
        enqueue(EventTypes.COMMISSION_CALCULATED, c.getSellerOrderId(), c.getSellerId(), p);
    }

    public void commissionAdjusted(UUID sellerId, UUID sellerOrderId, long adjustmentPaise, String reasonCode) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("sellerOrderId", sellerOrderId);
        p.put("sellerId", sellerId);
        p.put("adjustmentAmountPaise", adjustmentPaise);
        p.put("reasonCode", reasonCode);
        enqueue(EventTypes.COMMISSION_ADJUSTED, sellerOrderId, sellerId, p);
    }

    public void settlementCreated(Settlement s) {
        Map<String, Object> p = settlementPayload(s);
        p.put("settlementNumber", s.getSettlementNumber());
        p.put("period", Map.of("start", s.getPeriodStart().toString(), "end", s.getPeriodEnd().toString()));
        enqueue(EventTypes.SETTLEMENT_CREATED, s.getPublicId(), s.getSellerId(), p);
    }

    public void settlementPaid(Settlement s) {
        Map<String, Object> p = settlementPayload(s);
        p.put("paidAt", s.getPaidAt());
        p.put("paymentReference", s.getPaymentReference());
        enqueue(EventTypes.SETTLEMENT_PAID, s.getPublicId(), s.getSellerId(), p);
    }

    private Map<String, Object> settlementPayload(Settlement s) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("settlementId", s.getPublicId());
        p.put("sellerId", s.getSellerId());
        p.put("netPayablePaise", s.getNetPayablePaise());
        return p;
    }

    private void enqueue(String type, UUID aggregateId, UUID sellerId, Map<String, Object> payload) {
        var envelope = EventEnvelope.of(type, 1, PRODUCER, aggregateId.toString(), payload, null);
        outbox.save(new OutboxEvent(aggregateId.toString(), Topics.COMMISSION, sellerId.toString(), type,
            objectMapper.writeValueAsString(envelope)));
    }
}
