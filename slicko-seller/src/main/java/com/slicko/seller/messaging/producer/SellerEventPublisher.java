package com.slicko.seller.messaging.producer;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.slicko.common.event.EventEnvelope;
import com.slicko.common.event.EventTypes;
import com.slicko.common.event.Topics;
import com.slicko.seller.entity.Seller;
import com.slicko.seller.entity.SellerApplication;
import com.slicko.seller.messaging.outbox.OutboxEvent;
import com.slicko.seller.repository.OutboxRepository;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Writes seller events to the transactional outbox. ALWAYS called inside the same DB transaction
 * as the state change: the relay publishes only committed rows.
 */
@Component
public class SellerEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(SellerEventPublisher.class);
    private static final String PRODUCER = "seller-service";

    private final OutboxRepository outboxRepository;
    private final ObjectMapper objectMapper;

    public SellerEventPublisher(OutboxRepository outboxRepository, ObjectMapper objectMapper) {
        this.outboxRepository = outboxRepository;
        this.objectMapper = objectMapper;
    }

    public void applicationSubmitted(Seller seller, SellerApplication app) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("sellerId", seller.getPublicId());
        payload.put("applicationId", app.getPublicId());
        payload.put("authUserId", seller.getAuthUserId());
        payload.put("businessName", seller.getBusinessName());
        payload.put("businessType", seller.getBusinessType().name());
        payload.put("submittedAt", app.getSubmittedAt());
        enqueue(seller, EventTypes.SELLER_APPLICATION_SUBMITTED, payload);
    }

    public void approved(Seller seller) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("sellerId", seller.getPublicId());
        payload.put("authUserId", seller.getAuthUserId());
        payload.put("businessName", seller.getBusinessName());
        payload.put("fulfilmentType", seller.getFulfilmentType().name());
        payload.put("approvedAt", seller.getApprovedAt());
        payload.put("approvedBy", seller.getApprovedBy());
        enqueue(seller, EventTypes.SELLER_APPROVED, payload);
    }

    public void rejected(Seller seller, String reasonCode, String reason) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("sellerId", seller.getPublicId());
        payload.put("authUserId", seller.getAuthUserId());
        payload.put("reasonCode", reasonCode);
        payload.put("reason", reason);
        payload.put("rejectedAt", seller.getUpdatedAt());
        enqueue(seller, EventTypes.SELLER_REJECTED, payload);
    }

    public void suspended(Seller seller, String reasonCode, String reason, boolean blockFulfilment) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("sellerId", seller.getPublicId());
        payload.put("authUserId", seller.getAuthUserId());
        payload.put("reasonCode", reasonCode);
        payload.put("reason", reason);
        payload.put("suspendedAt", seller.getSuspendedAt());
        payload.put("blockFulfilment", blockFulfilment);
        enqueue(seller, EventTypes.SELLER_SUSPENDED, payload);
    }

    public void reinstated(Seller seller) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("sellerId", seller.getPublicId());
        payload.put("authUserId", seller.getAuthUserId());
        payload.put("reinstatedAt", seller.getUpdatedAt());
        enqueue(seller, EventTypes.SELLER_REINSTATED, payload);
    }

    public void deactivated(Seller seller, String reason) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("sellerId", seller.getPublicId());
        payload.put("authUserId", seller.getAuthUserId());
        payload.put("reason", reason);
        payload.put("deactivatedAt", seller.getDeactivatedAt());
        enqueue(seller, EventTypes.SELLER_DEACTIVATED, payload);
    }

    private void enqueue(Seller seller, String eventType, Map<String, Object> payload) {
        String aggregateId = seller.getPublicId().toString();
        EventEnvelope<Map<String, Object>> envelope =
                EventEnvelope.of(eventType, 1, PRODUCER, aggregateId, payload, null);
        OutboxEvent row = new OutboxEvent();
        row.setAggregateId(aggregateId);
        row.setTopic(Topics.SELLER);
        row.setEventKey(aggregateId);
        row.setEventType(eventType);
        row.setPayload(write(envelope));
        row.setHeaders(write(Map.of("correlationId",
                envelope.correlationId() == null ? "" : envelope.correlationId())));
        outboxRepository.save(row);
        log.debug("Outbox row queued: {} for seller {}", eventType, aggregateId);
    }

    private String write(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Cannot serialize outbox payload", ex);
        }
    }
}
