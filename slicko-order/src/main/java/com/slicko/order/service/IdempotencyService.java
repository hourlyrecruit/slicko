package com.slicko.order.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.slicko.order.entity.IdempotencyKey;
import com.slicko.order.exception.CheckoutException;
import com.slicko.order.repository.IdempotencyRepository;
import com.slicko.order.util.RequestHasher;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class IdempotencyService {

    private static final String CHECKOUT_ENDPOINT = "POST /api/v1/checkout";

    private final IdempotencyRepository idempotencyRepository;
    private final ObjectMapper objectMapper;
    private final RequestHasher requestHasher;
    private final EntityManager entityManager;

    @Transactional
    public void lockScope(UUID customerId, String idempotencyKey) {
        String scope = customerId + ":" + CHECKOUT_ENDPOINT + ":" + idempotencyKey;
        entityManager.createNativeQuery(
                "SELECT pg_advisory_xact_lock(hashtextextended(:scope, 0))")
            .setParameter("scope", scope)
            .getSingleResult();
        idempotencyRepository.deleteByCustomerAuthUserIdAndEndpointAndIdempotencyKeyAndExpiresAtBefore(
            customerId, CHECKOUT_ENDPOINT, idempotencyKey, Instant.now());
    }

    @Transactional(readOnly = true)
    public Optional<ReplayResult> findReplay(
        UUID customerId,
        String idempotencyKey,
        Object request
    ) {
        String requestHash = requestHasher.hash(request);

        return idempotencyRepository
            .findByCustomerAuthUserIdAndEndpointAndIdempotencyKey(
                customerId,
                CHECKOUT_ENDPOINT,
                idempotencyKey
            )
            .filter(record -> record.getExpiresAt().isAfter(Instant.now()))
            .map(record -> {
                if (!record.getRequestHash().equals(requestHash)) {
                    throw CheckoutException.idempotencyConflict();
                }

                try {
                    return new ReplayResult(
                        record.getResponseStatus(),
                        objectMapper.readTree(record.getResponseBody()),
                        record.getOrderId()
                    );
                } catch (JsonProcessingException exception) {
                    throw new IllegalStateException(
                        "Could not read stored idempotency response",
                        exception
                    );
                }
            });
    }

    /**
     * Store a failed checkout attempt in its own transaction, so the record
     * survives the rollback of the transaction that hit the failure. A retry
     * with the same key then replays the error instead of creating an order.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void storeFailure(
        UUID customerId,
        String idempotencyKey,
        Object request,
        int responseStatus,
        Object responseBody,
        UUID orderId
    ) {
        store(customerId, idempotencyKey, request, responseStatus, responseBody, orderId);
    }

    @Transactional
    public void store(
        UUID customerId,
        String idempotencyKey,
        Object request,
        int responseStatus,
        Object responseBody,
        UUID orderId
    ) {
        try {
            String hash = requestHasher.hash(request);
            IdempotencyKey record = IdempotencyKey.builder()
                .customerAuthUserId(customerId)
                .endpoint("POST /api/v1/checkout")
                .idempotencyKey(idempotencyKey)
                .requestHash(hash)
                .responseStatus(responseStatus)
                .responseBody(objectMapper.writeValueAsString(responseBody))
                .orderId(orderId)
                .expiresAt(Instant.now().plusSeconds(24 * 60 * 60))
                .build();
            idempotencyRepository.save(record);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Could not store idempotency response", exception);
        }
    }

    public record ReplayResult(
        int status,
        com.fasterxml.jackson.databind.JsonNode body,
        UUID orderId
    ) {}
}
