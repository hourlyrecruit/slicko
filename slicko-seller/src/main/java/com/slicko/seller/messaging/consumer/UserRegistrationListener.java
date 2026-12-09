package com.slicko.seller.messaging.consumer;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.slicko.common.event.Topics;
import com.slicko.seller.repository.ProcessedEventRepository;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;

/**
 * Consumes slicko.auth.user.v1. USER_REGISTERED creates nothing here (service doc s7.2): the
 * event is only recorded, so a replay cannot repeat an effect. Manual ack: commit after handling.
 */
@Component
public class UserRegistrationListener {

    private static final Logger log = LoggerFactory.getLogger(UserRegistrationListener.class);
    private static final String CONSUMER = "seller-service";

    private final ProcessedEventRepository processedEventRepository;
    private final ObjectMapper objectMapper;

    public UserRegistrationListener(ProcessedEventRepository processedEventRepository, ObjectMapper objectMapper) {
        this.processedEventRepository = processedEventRepository;
        this.objectMapper = objectMapper;
    }

    @KafkaListener(topics = Topics.AUTH, groupId = CONSUMER)
    public void onAuthEvent(ConsumerRecord<String, String> record, Acknowledgment ack) throws Exception {
        JsonNode node = objectMapper.readTree(record.value());
        JsonNode eventIdNode = node.get("eventId");
        if (eventIdNode == null || eventIdNode.isNull()) {
            throw new IllegalArgumentException("Event without eventId cannot be deduplicated");
        }
        UUID eventId = UUID.fromString(eventIdNode.asText());
        if (!processedEventRepository.existsById(eventId)) {
            processedEventRepository.save(new ProcessedEvent(eventId, CONSUMER));
            log.debug("Recorded auth event {} ({})", eventId, node.path("eventType").asText());
        }
        ack.acknowledge();
    }
}
