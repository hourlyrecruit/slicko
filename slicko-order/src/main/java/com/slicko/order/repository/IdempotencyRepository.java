package com.slicko.order.repository;

import com.slicko.order.entity.IdempotencyKey;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface IdempotencyRepository
    extends JpaRepository<IdempotencyKey, Long> {

    Optional<IdempotencyKey> findByCustomerAuthUserIdAndEndpointAndIdempotencyKey(
        UUID customerAuthUserId,
        String endpoint,
        String idempotencyKey
    );

    boolean existsByCustomerAuthUserIdAndEndpointAndIdempotencyKey(
        UUID customerAuthUserId,
        String endpoint,
        String idempotencyKey
    );

    long deleteByCustomerAuthUserIdAndEndpointAndIdempotencyKeyAndExpiresAtBefore(
        UUID customerAuthUserId,
        String endpoint,
        String idempotencyKey,
        Instant expiryTime
    );

    long deleteByExpiresAtBefore(Instant expiryTime);
}
