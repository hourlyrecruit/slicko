
package com.slicko.inventory.repository;

import com.slicko.inventory.entity.InventoryReservation;
import com.slicko.inventory.enums.ReservationStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;

public interface InventoryReservationRepository
    extends JpaRepository<InventoryReservation, Long> {

    List<InventoryReservation> findByOrderId(
        Long orderId
    );

    List<InventoryReservation> findByOrderIdAndStatus(
        Long orderId,
        ReservationStatus status
    );

    List<InventoryReservation> findByStatusAndExpiresAtBefore(
        ReservationStatus status,
        LocalDateTime expiresAt
    );
}
