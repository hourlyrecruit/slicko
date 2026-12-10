
package com.slicko.inventory.mapper;

import com.slicko.inventory.dto.response.ReservationLineResponse;
import com.slicko.inventory.dto.response.ReservationResponse;
import com.slicko.inventory.entity.InventoryReservation;
import com.slicko.inventory.enums.ReservationStatus;

import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

@Component
public class ReservationMapper {

    /**
     * Convert a single reservation entity into response DTO.
     */
    public ReservationLineResponse toLineResponse(
        InventoryReservation reservation) {

        if (reservation == null) {
            return null;
        }

        return new ReservationLineResponse(
            reservation.getId(),
            reservation.getInventory().getId(),
            reservation.getInventory().getProductId(),
            reservation.getInventory().getSellerId(),
            reservation.getInventory().getSku(),
            reservation.getQuantity(),
            reservation.getStatus(),
            reservation.getExpiresAt()
        );
    }

    /**
     * Convert a list of reservation entities into ReservationResponse.
     *
     * Idempotency key is passed separately because the current
     * InventoryReservation entity does not store that key.
     */
    public ReservationResponse toResponse(
        Long orderId,
        String idempotencyKey,
        List<InventoryReservation> reservations) {

        if (reservations == null || reservations.isEmpty()) {
            return new ReservationResponse(
                orderId,
                idempotencyKey,
                null,
                List.of(),
                null,
                null
            );
        }

        List<ReservationLineResponse> items =
            reservations.stream()
                .map(this::toLineResponse)
                .toList();

        ReservationStatus overallStatus =
            getOverallStatus(reservations);

        LocalDateTime createdAt =
            reservations.stream()
                .map(InventoryReservation::getCreatedAt)
                .filter(Objects::nonNull)
                .min(LocalDateTime::compareTo)
                .orElse(null);

        LocalDateTime expiresAt =
            reservations.stream()
                .map(InventoryReservation::getExpiresAt)
                .filter(Objects::nonNull)
                .min(LocalDateTime::compareTo)
                .orElse(null);

        return new ReservationResponse(
            orderId,
            idempotencyKey,
            overallStatus,
            items,
            createdAt,
            expiresAt
        );
    }

    /**
     * Determine the overall status of all reservation lines.
     *
     * If every line has the same status, return that status.
     * If statuses differ, return null.
     */
    private ReservationStatus getOverallStatus(
        List<InventoryReservation> reservations) {

        ReservationStatus firstStatus =
            reservations.get(0).getStatus();

        boolean allSameStatus =
            reservations.stream()
                .allMatch(reservation ->
                    reservation.getStatus() == firstStatus
                );

        return allSameStatus ? firstStatus : null;
    }
}
