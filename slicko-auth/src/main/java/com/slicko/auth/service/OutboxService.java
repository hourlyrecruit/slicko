package com.slicko.auth.service;

import com.slicko.auth.entity.OutboxEvent;
import java.time.OffsetDateTime;
import com.slicko.auth.repository.OutboxEventRepository;
import com.slicko.common.event.EventEnvelope;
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
    public void publishUserRegistered(UUID userId, String email, String firstName, String lastName) {
        String payload = "{\"userId\":\"" + userId + "\",\"email\":\"" + email + "\",\"firstName\":\"" + firstName + "\",\"lastName\":\"" + lastName + "\",\"registeredAt\":\"" + java.time.Instant.now() + "\"}";
        save(userId.toString(), "slicko.auth.user.v1", userId.toString(), "USER_REGISTERED", payload);
    }

    @Transactional
    public void publishEmailVerified(UUID userId, String email) {
        String payload = "{\"userId\":\"" + userId + "\",\"email\":\"" + email + "\",\"verifiedAt\":\"" + java.time.Instant.now() + "\"}";
        save(userId.toString(), "slicko.auth.user.v1", userId.toString(), "USER_EMAIL_VERIFIED", payload);
    }

    @Transactional
    public void publishPasswordResetCompleted(UUID userId) {
        String payload = "{\"userId\":\"" + userId + "\",\"resetAt\":\"" + java.time.Instant.now() + "\"}";
        save(userId.toString(), "slicko.auth.user.v1", userId.toString(), "PASSWORD_RESET_COMPLETED", payload);
    }

    @Transactional
    public void publishAccountLocked(UUID userId, String email, OffsetDateTime until, int attempts) {
        String payload = "{\"userId\":\"" + userId + "\",\"email\":\"" + email + "\",\"lockedUntil\":\"" + until + "\",\"failedAttempts\":" + attempts + "}";
        save(userId.toString(), "slicko.auth.user.v1", userId.toString(), "ACCOUNT_LOCKED", payload);
    }

    @Transactional
    public void publishUserRoleChanged(UUID userId, java.util.List<String> roles, String changeType, String roleCode) {
        String payload = "{\"userId\":\"" + userId + "\",\"roles\":" + toJson(roles) + ",\"changeType\":\"" + changeType + "\",\"roleCode\":\"" + roleCode + "\",\"changedAt\":\"" + java.time.Instant.now() + "\"}";
        save(userId.toString(), "slicko.auth.user.v1", userId.toString(), "USER_ROLE_CHANGED", payload);
    }

    private void save(String aggregateId, String topic, String key, String eventType, String payload) {
        OutboxEvent e = new OutboxEvent();
        e.setAggregateId(aggregateId);
        e.setTopic(topic);
        e.setEventKey(key);
        e.setEventType(eventType);
        e.setPayload(payload);
        outboxRepository.save(e);
    }

    private String toJson(java.util.List<String> list) {
        try { return mapper.writeValueAsString(list); } catch (Exception e) { return "[]"; }
    }
}