package com.slicko.user.messaging.consumer;

import com.slicko.common.event.EventTypes;
import com.slicko.common.event.Topics;
import com.slicko.user.entity.ProcessedEvent;
import com.slicko.user.repository.ProcessedEventRepository;
import com.slicko.user.service.ProfileService;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Component
public class RegistrationListener {
    private static final Logger log = LoggerFactory.getLogger(RegistrationListener.class);
    private static final String GROUP = "user-service";

    private final ProfileService profileService;
    private final ProcessedEventRepository processedRepo;
    private final ObjectMapper mapper = new ObjectMapper();

    public RegistrationListener(ProfileService profileService, ProcessedEventRepository processedRepo) {
        this.profileService = profileService;
        this.processedRepo = processedRepo;
    }

    @KafkaListener(topics = Topics.AUTH, groupId = GROUP)
    public void onMessage(ConsumerRecord<String, String> record) {
        try {
            JsonNode root = mapper.readTree(record.value());
            String eventType = text(root, "eventType");
            String eventIdStr = text(root, "eventId");
            UUID eventId = eventIdStr != null ? UUID.fromString(eventIdStr) : null;
            if (eventId != null && processedRepo.existsByConsumerGroupAndEventId(GROUP, eventId)) {
                return;
            }
            JsonNode payload = root.get("payload");
            if (EventTypes.USER_REGISTERED.equals(eventType)) {
                String userIdStr = payload != null ? text(payload, "userId") : text(root, "aggregateId");
                String email = payload != null ? text(payload, "email") : null;
                String firstName = payload != null ? text(payload, "firstName") : null;
                String lastName = payload != null ? text(payload, "lastName") : null;
                if (userIdStr != null) {
                    profileService.createFromRegistration(UUID.fromString(userIdStr), email, firstName, lastName);
                }
            } else if (EventTypes.USER_EMAIL_VERIFIED.equals(eventType)) {
                String userIdStr = payload != null ? text(payload, "userId") : text(root, "aggregateId");
                if (userIdStr != null) {
                    profileService.markEmailVerified(UUID.fromString(userIdStr));
                }
            }
            if (eventId != null) {
                try {
                    ProcessedEvent pe = new ProcessedEvent();
                    pe.setConsumerGroup(GROUP);
                    pe.setEventId(eventId);
                    processedRepo.save(pe);
                } catch (DataIntegrityViolationException ignored) {
                    // already processed
                }
            }
        } catch (Exception e) {
            log.error("Failed to process auth event", e);
            throw new RuntimeException(e);
        }
    }

    private String text(JsonNode node, String field) {
        return (node != null && node.has(field) && !node.get(field).isNull()) ? node.get(field).asText() : null;
    }
}