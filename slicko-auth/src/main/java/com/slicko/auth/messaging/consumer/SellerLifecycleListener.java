package com.slicko.auth.messaging.consumer;

import com.slicko.auth.repository.ProcessedEventRepository;
import com.slicko.auth.service.RoleService;
import com.slicko.common.event.EventTypes;
import com.slicko.common.event.Topics;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Component
public class SellerLifecycleListener {
    private static final Logger log = LoggerFactory.getLogger(SellerLifecycleListener.class);
    private static final String GROUP = "auth-service";

    private final RoleService roleService;
    private final ProcessedEventRepository processedRepo;
    private final ObjectMapper mapper = new ObjectMapper();

    public SellerLifecycleListener(RoleService roleService, ProcessedEventRepository processedRepo) {
        this.roleService = roleService;
        this.processedRepo = processedRepo;
    }

    @KafkaListener(topics = Topics.SELLER, groupId = GROUP)
    public void onMessage(ConsumerRecord<String, String> record) {
        try {
            JsonNode root = mapper.readTree(record.value());
            String eventType = text(root, "eventType");
            String eventIdStr = text(root, "eventId");
            UUID eventId = eventIdStr != null ? UUID.fromString(eventIdStr) : null;
            if (eventId != null && processedRepo.existsByConsumerGroupAndEventId(GROUP, eventId)) {
                return; // already processed
            }
            JsonNode payload = root.get("payload");
            String userIdStr = payload != null ? text(payload, "userId") : null;
            if (userIdStr == null) userIdStr = text(root, "aggregateId");
            UUID userId = userIdStr != null ? UUID.fromString(userIdStr) : null;
            if (userId == null) {
                log.warn("No userId in seller event");
                return;
            }
            if (EventTypes.SELLER_APPROVED.equals(eventType) || "SELLER_REINSTATED".equals(eventType)) {
                roleService.grantRole(userId, new com.slicko.auth.dto.request.GrantRoleRequest("SELLER", eventType), null);
            } else if (EventTypes.SELLER_SUSPENDED.equals(eventType) || EventTypes.SELLER_REJECTED.equals(eventType)
                    || "SELLER_DEACTIVATED".equals(eventType)) {
                roleService.revokeRole(userId, "SELLER");
            }
            if (eventId != null) {
                com.slicko.auth.entity.ProcessedEvent pe = new com.slicko.auth.entity.ProcessedEvent();
                pe.setConsumerGroup(GROUP);
                pe.setEventId(eventId);
                processedRepo.save(pe);
            }
        } catch (Exception e) {
            log.error("Failed to process seller event", e);
            throw new RuntimeException(e);
        }
    }

    private String text(JsonNode node, String field) {
        return (node != null && node.has(field) && !node.get(field).isNull()) ? node.get(field).asText() : null;
    }
}