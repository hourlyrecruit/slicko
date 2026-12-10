package com.slicko.auth.repository;

import com.slicko.auth.entity.VerificationToken;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface VerificationTokenRepository extends JpaRepository<VerificationToken, UUID> {
    Optional<VerificationToken> findByTokenHash(String tokenHash);
    Optional<VerificationToken> findTopByUserIdOrderByCreatedAtDesc(UUID userId);
}