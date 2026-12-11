package com.slicko.inventory.repository;

import com.slicko.inventory.entity.InventoryReservation;
import com.slicko.inventory.enums.ReservationStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface InventoryReservationRepository
    extends JpaRepository<InventoryReservation, Long> {

    Optional<InventoryReservation> findByPublicId(UUID publicId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM InventoryReservation r WHERE r.publicId = :publicId")
    Optional<InventoryReservation> findByPublicIdForUpdate(@Param("publicId") UUID publicId);

    List<InventoryReservation> findByReservationKey(String reservationKey);

    List<InventoryReservation> findByOrderId(UUID orderId);

    List<InventoryReservation> findByOrderIdAndStatus(UUID orderId, ReservationStatus status);

    List<InventoryReservation> findByStatusAndExpiresAtBefore(
        ReservationStatus status,
        Instant expiresAt
    );
}
