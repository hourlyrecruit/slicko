package com.slicko.user.repository;

import com.slicko.user.entity.CustomerProfile;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CustomerProfileRepository extends JpaRepository<CustomerProfile, Long> {
    Optional<CustomerProfile> findByAuthUserId(UUID authUserId);
    Optional<CustomerProfile> findByPublicId(UUID publicId);
    boolean existsByAuthUserId(UUID authUserId);

    @Query("SELECT p FROM CustomerProfile p WHERE (:q IS NULL OR LOWER(p.email) LIKE LOWER(CONCAT('%',:q,'%')) " +
            "OR LOWER(COALESCE(p.firstName,'')) LIKE LOWER(CONCAT('%',:q,'%')) " +
            "OR LOWER(COALESCE(p.lastName,'')) LIKE LOWER(CONCAT('%',:q,'%')))")
    Page<CustomerProfile> search(@Param("q") String q, Pageable pageable);
}