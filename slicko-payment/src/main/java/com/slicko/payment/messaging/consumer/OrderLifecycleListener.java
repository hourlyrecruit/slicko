package com.slicko.payment.messaging.consumer;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.slicko.payment.service.PaymentManagementService;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;

@Component
public class OrderLifecycleListener {
    private final ObjectMapper objectMapper;
    private final PaymentManagementService service;

    public OrderLifecycleListener(ObjectMapper objectMapper, PaymentManagementService service) {
        this.objectMapper = objectMapper;
        this.service = service;
    }

    @KafkaListener(
        topics = "${slicko.payment.order-topic:slicko.order.order.v1}",
        groupId = "${spring.kafka.consumer.group-id:payment-service}"
    )
    public void consume(String message, Acknowledgment acknowledgment) {
        try {
            JsonNode event = objectMapper.readTree(message);
            service.consumeOrderEvent(event);
            acknowledgment.acknowledge();
        } catch (Exception exception) {
            throw new IllegalStateException("Could not process order lifecycle event", exception);
        }
    }
}
