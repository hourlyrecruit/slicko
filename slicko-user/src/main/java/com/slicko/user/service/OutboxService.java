package com.slicko.user.service;

import com.slicko.user.entity.OutboxEvent;
import com.slicko.user.repository.OutboxEventRepository;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
public class OutboxService {
    private final OutboxEventRepository outboxRepository;
    private final ObjectMapper mapper = new ObjectMapper();

    public OutboxService(OutboxEventRepository outboxRepository) {
        this.outboxRepository = outboxRepository;
    }

    @Transactional
    public void publishCustomerProfileCreated(UUID customerId, UUID authUserId, String email, String firstName, String lastName) {
        String payload;
        try {
            var node = mapper.createObjectNode();
            node.put("customerId", customerId.toString());
            node.put("authUserId", authUserId.toString());
            node.put("email", email);
            node.put("firstName", firstName);
            node.put("lastName", lastName);
            node.put("createdAt", java.time.Instant.now().toString());
            payload = mapper.writeValueAsString(node);
        } catch (Exception e) {
            payload = "{}";
        }
        OutboxEvent e = new OutboxEvent();
        e.setAggregateId(customerId.toString());
        e.setTopic("slicko.user.profile.v1");
        e.setEventKey(customerId.toString());
        e.setEventType("CUSTOMER_PROFILE_CREATED");
        e.setPayload(payload);
        outboxRepository.save(e);
    }
}