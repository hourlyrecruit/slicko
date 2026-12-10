
package com.slicko.inventory.service;

import com.slicko.inventory.dto.request.ReserveRequest;
import com.slicko.inventory.dto.request.ReservationLineRequest;
import com.slicko.inventory.dto.response.ReservationLineResponse;
import com.slicko.inventory.dto.response.ReservationResponse;
import com.slicko.inventory.entity.Inventory;
import com.slicko.inventory.entity.InventoryReservation;
import com.slicko.inventory.enums.MovementType;
import com.slicko.inventory.enums.ReservationStatus;
import com.slicko.inventory.exception.InsufficientStockException;
import com.slicko.inventory.exception.ReservationNotActiveException;
import com.slicko.inventory.exception.StockNotFoundException;
import com.slicko.inventory.repository.InventoryRepository;
import com.slicko.inventory.repository.InventoryReservationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Service
public class ReservationService {

    private final InventoryRepository inventoryRepository;
    private final InventoryReservationRepository reservationRepository;
    private final MovementLedger movementLedger;
    private final LowStockNotifier lowStockNotifier;

    public ReservationService(
        InventoryRepository inventoryRepository,
        InventoryReservationRepository reservationRepository,
        MovementLedger movementLedger,
        LowStockNotifier lowStockNotifier) {

        this.inventoryRepository = inventoryRepository;
        this.reservationRepository = reservationRepository;
        this.movementLedger = movementLedger;
        this.lowStockNotifier = lowStockNotifier;
    }

    @Transactional
    public ReservationResponse reserveStock(ReserveRequest request) {

        if (!request.expiresAt().isAfter(LocalDateTime.now())) {
            throw new IllegalArgumentException(
                "Reservation expiry must be in the future");
        }

        if (!reservationRepository.findByOrderId(request.orderId()).isEmpty()) {
            throw new IllegalArgumentException(
                "A reservation already exists for order ID: "
                    + request.orderId());
        }

        List<InventoryReservation> reservations = new ArrayList<>();

        for (ReservationLineRequest line : request.items()) {

            Inventory inventory = inventoryRepository
                .findByProductAndSellerForUpdate(
                    line.productId(), line.sellerId())
                .orElseThrow(() ->
                    new StockNotFoundException(
                        line.productId(), line.sellerId()));

            if (!Boolean.TRUE.equals(inventory.getActive())) {
                throw new IllegalStateException(
                    "Inventory is inactive for product ID: "
                        + line.productId());
            }

            if (inventory.getAvailableQuantity() < line.quantity()) {
                throw new InsufficientStockException(
                    line.productId(),
                    line.quantity(),
                    inventory.getAvailableQuantity());
            }

            inventory.setAvailableQuantity(
                inventory.getAvailableQuantity() - line.quantity());

            inventory.setReservedQuantity(
                inventory.getReservedQuantity() + line.quantity());

            inventoryRepository.save(inventory);

            InventoryReservation reservation =
                new InventoryReservation();

            reservation.setInventory(inventory);
            reservation.setOrderId(request.orderId());
            reservation.setQuantity(line.quantity());
            reservation.setStatus(ReservationStatus.RESERVED);
            reservation.setExpiresAt(request.expiresAt());

            InventoryReservation savedReservation =
                reservationRepository.save(reservation);

            reservations.add(savedReservation);

            movementLedger.record(
                inventory,
                MovementType.RESERVED,
                line.quantity(),
                String.valueOf(request.orderId()),
                null,
                "Stock reserved for order",
                null
            );

            lowStockNotifier.checkAndNotify(inventory);
        }

        return toReservationResponse(
            request.orderId(),
            request.idempotencyKey(),
            reservations
        );
    }

    @Transactional
    public ReservationResponse commitReservation(Long orderId) {

        List<InventoryReservation> reservations =
            reservationRepository.findByOrderIdAndStatus(
                orderId, ReservationStatus.RESERVED);

        if (reservations.isEmpty()) {
            throw new ReservationNotActiveException(
                "No active reservation found for order ID: " + orderId);
        }

        for (InventoryReservation reservation : reservations) {

            if (!reservation.getExpiresAt().isAfter(LocalDateTime.now())) {
                throw new ReservationNotActiveException(
                    reservation.getId(), "EXPIRED");
            }

            Inventory inventory = inventoryRepository
                .findByIdForUpdate(reservation.getInventory().getId())
                .orElseThrow(() ->
                    new StockNotFoundException(
                        reservation.getInventory().getId()));

            int quantity = reservation.getQuantity();

            inventory.setTotalQuantity(
                inventory.getTotalQuantity() - quantity);

            inventory.setReservedQuantity(
                inventory.getReservedQuantity() - quantity);

            inventoryRepository.save(inventory);

            reservation.setStatus(ReservationStatus.COMMITTED);
            reservationRepository.save(reservation);

            movementLedger.record(
                inventory,
                MovementType.STOCK_OUT,
                quantity,
                String.valueOf(orderId),
                null,
                "Reserved stock committed for order",
                null
            );
        }

        return toReservationResponse(
            orderId,
            null,
            reservationRepository.findByOrderId(orderId)
        );
    }

    @Transactional
    public ReservationResponse releaseReservation(
        Long orderId, String reason) {

        List<InventoryReservation> reservations =
            reservationRepository.findByOrderIdAndStatus(
                orderId, ReservationStatus.RESERVED);

        if (reservations.isEmpty()) {
            throw new ReservationNotActiveException(
                "No active reservation found for order ID: " + orderId);
        }

        for (InventoryReservation reservation : reservations) {

            Inventory inventory = inventoryRepository
                .findByIdForUpdate(reservation.getInventory().getId())
                .orElseThrow(() ->
                    new StockNotFoundException(
                        reservation.getInventory().getId()));

            int quantity = reservation.getQuantity();

            inventory.setReservedQuantity(
                inventory.getReservedQuantity() - quantity);

            inventory.setAvailableQuantity(
                inventory.getAvailableQuantity() + quantity);

            inventoryRepository.save(inventory);

            reservation.setStatus(ReservationStatus.RELEASED);
            reservationRepository.save(reservation);

            movementLedger.record(
                inventory,
                MovementType.RELEASED,
                quantity,
                String.valueOf(orderId),
                null,
                reason,
                null
            );

            lowStockNotifier.checkAndNotify(inventory);
        }

        return toReservationResponse(
            orderId,
            null,
            reservationRepository.findByOrderId(orderId)
        );
    }

    @Transactional
    public int expireReservations() {

        List<InventoryReservation> expiredReservations =
            reservationRepository.findByStatusAndExpiresAtBefore(
                ReservationStatus.RESERVED,
                LocalDateTime.now());

        int expiredCount = 0;

        for (InventoryReservation reservation : expiredReservations) {

            Inventory inventory = inventoryRepository
                .findByIdForUpdate(reservation.getInventory().getId())
                .orElseThrow(() ->
                    new StockNotFoundException(
                        reservation.getInventory().getId()));

            int quantity = reservation.getQuantity();

            inventory.setReservedQuantity(
                inventory.getReservedQuantity() - quantity);

            inventory.setAvailableQuantity(
                inventory.getAvailableQuantity() + quantity);

            inventoryRepository.save(inventory);

            reservation.setStatus(ReservationStatus.EXPIRED);
            reservationRepository.save(reservation);

            movementLedger.record(
                inventory,
                MovementType.RELEASED,
                quantity,
                String.valueOf(reservation.getOrderId()),
                null,
                "Reservation expired automatically",
                null
            );

            lowStockNotifier.checkAndNotify(inventory);

            expiredCount++;
        }

        return expiredCount;
    }

    @Transactional(readOnly = true)
    public ReservationResponse getReservation(Long orderId) {

        List<InventoryReservation> reservations =
            reservationRepository.findByOrderId(orderId);

        if (reservations.isEmpty()) {
            throw new ReservationNotActiveException(
                "Reservation not found for order ID: " + orderId);
        }

        return toReservationResponse(orderId, null, reservations);
    }

    private ReservationResponse toReservationResponse(
        Long orderId,
        String idempotencyKey,
        List<InventoryReservation> reservations) {

        List<ReservationLineResponse> items = reservations.stream()
            .map(reservation -> {
                Inventory inventory = reservation.getInventory();

                return new ReservationLineResponse(
                    reservation.getId(),
                    inventory.getId(),
                    inventory.getProductId(),
                    inventory.getSellerId(),
                    inventory.getSku(),
                    reservation.getQuantity(),
                    reservation.getStatus(),
                    reservation.getExpiresAt()
                );
            })
            .toList();

        ReservationStatus overallStatus = reservations.stream()
            .map(InventoryReservation::getStatus)
            .distinct()
            .count() == 1
            ? reservations.get(0).getStatus()
            : null;

        LocalDateTime createdAt = reservations.stream()
            .map(InventoryReservation::getCreatedAt)
            .min(LocalDateTime::compareTo)
            .orElse(null);

        LocalDateTime expiresAt = reservations.stream()
            .map(InventoryReservation::getExpiresAt)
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
}
