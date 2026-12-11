package com.slicko.mapper;

import com.slicko.inventory.dto.response.ReservationLineResponse;
import com.slicko.inventory.dto.response.ReservationResponse;
import com.slicko.inventory.entity.InventoryReservation;
import com.slicko.inventory.enums.ReservationStatus;

import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Component
public class ReservationMapper {

    public ReservationLineResponse toLineResponse(InventoryReservation reservation) {
        if (reservation == null) {
            return null;
        }
        return new ReservationLineResponse(
            reservation.getPublicId(),
            reservation.getSku(),
            reservation.getQuantity(),
            reservation.getStatus().name()
        );
    }

    public ReservationResponse toResponse(List<InventoryReservation> reservations) {
        if (reservations == null || reservations.isEmpty()) {
            return new ReservationResponse(null, null, null, List.of());
        }

        List<ReservationLineResponse> lines = reservations.stream()
            .map(this::toLineResponse)
            .toList();

        UUID orderId = reservations.get(0).getOrderId();
        String status = overallStatus(reservations);
        Instant expiresAt = reservations.stream()
            .map(InventoryReservation::getExpiresAt)
            .filter(Objects::nonNull)
            .max(Instant::compareTo)
            .orElse(null);

        return new ReservationResponse(orderId, status, expiresAt, lines);
    }

    private String overallStatus(List<InventoryReservation> reservations) {
        ReservationStatus first = reservations.get(0).getStatus();
        boolean allSame = reservations.stream()
            .allMatch(reservation -> reservation.getStatus() == first);
        return allSame ? first.name() : "MIXED";
    }
}
