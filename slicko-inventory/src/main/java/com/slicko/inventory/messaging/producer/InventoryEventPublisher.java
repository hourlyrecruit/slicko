
package com.slicko.inventory.messaging.producer;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import com.slicko.inventory.messaging.event.InventoryEvent;
import com.slicko.inventory.messaging.outbox.OutboxEvent;
import com.slicko.inventory.messaging.outbox.OutboxRepository;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.UUID;

@Component
public class InventoryEventPublisher {

    private final OutboxRepository outboxRepository;
    private final ObjectMapper objectMapper;

    @Value("${slicko.kafka.topics.inventory:slicko.inventory.inventory.v1}")
    private String inventoryTopic;

    public InventoryEventPublisher(
        OutboxRepository outboxRepository,
        ObjectMapper objectMapper) {
        this.outboxRepository = outboxRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void publish(InventoryEvent event) {

        try {
            OutboxEvent outboxEvent = new OutboxEvent();

            outboxEvent.setEventId(UUID.randomUUID().toString());
            outboxEvent.setTopic(inventoryTopic);
            outboxEvent.setEventKey(
                event.orderId() != null
                    ? event.orderId().toString()
                    : event.productId() != null
                      ? event.productId().toString()
                      : UUID.randomUUID().toString()
            );
            outboxEvent.setEventType(event.eventType());
            outboxEvent.setPayload(
                objectMapper.writeValueAsString(event)
            );
            outboxEvent.setStatus("PENDING");
            outboxEvent.setAttempts(0);
            outboxEvent.setNextAttemptAt(LocalDateTime.now());

            outboxRepository.save(outboxEvent);

        } catch (JsonProcessingException exception) {
            throw new IllegalStateException(
                "Unable to serialize inventory event.",
                exception
            );
        }
    }
}
