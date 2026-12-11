package com.slicko.inventory.service;

import com.slicko.inventory.dto.request.ReservationLineRequest;
import com.slicko.inventory.dto.request.ReserveRequest;
import com.slicko.inventory.dto.response.ReservationResponse;
import com.slicko.inventory.entity.Inventory;
import com.slicko.inventory.entity.InventoryReservation;
import com.slicko.inventory.enums.MovementType;
import com.slicko.inventory.enums.ReservationStatus;
import com.slicko.common.error.ConflictException;
import com.slicko.inventory.exception.InsufficientStockException;
import com.slicko.inventory.exception.ReservationNotActiveException;
import com.slicko.inventory.exception.StockNotFoundException;
import com.slicko.inventory.repository.InventoryRepository;
import com.slicko.inventory.repository.InventoryReservationRepository;
import com.slicko.inventory.util.ReservationKeyFactory;
import com.slicko.mapper.ReservationMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Reservation contract documented in inventory-service.md s6.4-6.5.
 *
 * A reserve request carries a UUID order, a TTL and lines of {sellerId UUID, sku, quantity}.
 * Each line gets its own public reservation id. The order service commits or releases a line
 * by that public id. The Idempotency-Key header makes a retried reserve request harmless.
 */
@Service
public class ReservationService {

    private final InventoryRepository inventoryRepository;
    private final InventoryReservationRepository reservationRepository;
    private final MovementLedger movementLedger;
    private final LowStockNotifier lowStockNotifier;
    private final ReservationMapper reservationMapper;

    public ReservationService(
        InventoryRepository inventoryRepository,
        InventoryReservationRepository reservationRepository,
        MovementLedger movementLedger,
        LowStockNotifier lowStockNotifier,
        ReservationMapper reservationMapper
    ) {
        this.inventoryRepository = inventoryRepository;
        this.reservationRepository = reservationRepository;
        this.movementLedger = movementLedger;
        this.lowStockNotifier = lowStockNotifier;
        this.reservationMapper = reservationMapper;
    }

    @Transactional
    public ReservationResponse reserveStock(ReserveRequest request, String idempotencyKey) {
        String reservationKey = ReservationKeyFactory.getOrGenerateIdempotencyKey(idempotencyKey);
        ReservationKeyFactory.validateIdempotencyKey(reservationKey);

        List<InventoryReservation> replay = reservationRepository.findByReservationKey(reservationKey);
        if (!replay.isEmpty()) {
            if (!replay.get(0).getOrderId().equals(request.orderId())) {
                throw new IllegalArgumentException(
                    "Idempotency key was already used for a different order");
            }
            return reservationMapper.toResponse(replay);
        }

        if (!reservationRepository.findByOrderId(request.orderId()).isEmpty()) {
            throw new ConflictException(
                "A reservation already exists for order ID: " + request.orderId());
        }

        Instant expiresAt = Instant.now().plus(request.ttlMinutes(), ChronoUnit.MINUTES);
        List<InventoryReservation> reservations = new ArrayList<>();

        for (ReservationLineRequest line : request.lines()) {
            Inventory inventory = inventoryRepository
                .findBySellerAndSkuForUpdate(line.sellerId(), line.sku())
                .orElseThrow(() -> new StockNotFoundException(line.sellerId(), line.sku()));

            if (!Boolean.TRUE.equals(inventory.getActive())) {
                throw new IllegalStateException(
                    "Inventory is inactive for SKU: " + line.sku());
            }
            if (inventory.getAvailableQuantity() < line.quantity()) {
                throw new InsufficientStockException(
                    line.sku(), line.quantity(), inventory.getAvailableQuantity());
            }

            inventory.setAvailableQuantity(inventory.getAvailableQuantity() - line.quantity());
            inventory.setReservedQuantity(inventory.getReservedQuantity() + line.quantity());
            inventoryRepository.save(inventory);

            InventoryReservation reservation = new InventoryReservation();
            reservation.setPublicId(UUID.randomUUID());
            reservation.setReservationKey(reservationKey);
            reservation.setInventory(inventory);
            reservation.setOrderId(request.orderId());
            reservation.setSku(line.sku());
            reservation.setQuantity(line.quantity());
            reservation.setStatus(ReservationStatus.RESERVED);
            reservation.setExpiresAt(expiresAt);
            reservations.add(reservationRepository.save(reservation));

            movementLedger.record(
                inventory,
                MovementType.RESERVED,
                line.quantity(),
                request.orderId().toString(),
                null,
                "Stock reserved for order",
                null
            );
            lowStockNotifier.checkAndNotify(inventory);
        }

        return reservationMapper.toResponse(reservations);
    }

    @Transactional
    public ReservationResponse commitReservation(UUID reservationId) {
        InventoryReservation reservation = lock(reservationId);

        if (reservation.getStatus() == ReservationStatus.COMMITTED) {
            return reservationMapper.toResponse(List.of(reservation));
        }
        requireReserved(reservation);
        if (!reservation.getExpiresAt().isAfter(Instant.now())) {
            throw new ReservationNotActiveException(reservationId, "EXPIRED");
        }

        Inventory inventory = inventoryRepository
            .findByIdForUpdate(reservation.getInventory().getId())
            .orElseThrow(() -> new StockNotFoundException(reservation.getInventory().getId()));

        int quantity = reservation.getQuantity();
        inventory.setTotalQuantity(inventory.getTotalQuantity() - quantity);
        inventory.setReservedQuantity(inventory.getReservedQuantity() - quantity);
        inventoryRepository.save(inventory);

        reservation.setStatus(ReservationStatus.COMMITTED);
        reservationRepository.save(reservation);

        movementLedger.record(
            inventory,
            MovementType.STOCK_OUT,
            quantity,
            reservation.getOrderId().toString(),
            null,
            "Reserved stock committed for order",
            null
        );

        return reservationMapper.toResponse(List.of(reservation));
    }

    @Transactional
    public ReservationResponse releaseReservation(UUID reservationId, String reason) {
        InventoryReservation reservation = lock(reservationId);

        if (reservation.getStatus() == ReservationStatus.RELEASED) {
            return reservationMapper.toResponse(List.of(reservation));
        }
        if (reservation.getStatus() == ReservationStatus.COMMITTED) {
            throw new ReservationNotActiveException(reservationId, "COMMITTED");
        }
        requireReserved(reservation);

        Inventory inventory = inventoryRepository
            .findByIdForUpdate(reservation.getInventory().getId())
            .orElseThrow(() -> new StockNotFoundException(reservation.getInventory().getId()));

        int quantity = reservation.getQuantity();
        inventory.setReservedQuantity(inventory.getReservedQuantity() - quantity);
        inventory.setAvailableQuantity(inventory.getAvailableQuantity() + quantity);
        inventoryRepository.save(inventory);

        reservation.setStatus(ReservationStatus.RELEASED);
        reservationRepository.save(reservation);

        movementLedger.record(
            inventory,
            MovementType.RELEASED,
            quantity,
            reservation.getOrderId().toString(),
            null,
            reason,
            null
        );
        lowStockNotifier.checkAndNotify(inventory);

        return reservationMapper.toResponse(List.of(reservation));
    }

    @Transactional
    public ReservationResponse commitReservationsForOrder(UUID orderId) {
        List<InventoryReservation> reserved = reservationRepository
            .findByOrderIdAndStatus(orderId, ReservationStatus.RESERVED);
        if (reserved.isEmpty()) {
            throw new ReservationNotActiveException(
                "No active reservation found for order ID: " + orderId);
        }
        List<InventoryReservation> committed = new ArrayList<>();
        for (InventoryReservation reservation : reserved) {
            committed.add(commitOne(reservation));
        }
        return reservationMapper.toResponse(committed);
    }

    @Transactional
    public ReservationResponse releaseReservationsForOrder(UUID orderId, String reason) {
        List<InventoryReservation> reserved = reservationRepository
            .findByOrderIdAndStatus(orderId, ReservationStatus.RESERVED);
        if (reserved.isEmpty()) {
            // Compensation is retried. No active row is a success, not an error.
            return new ReservationResponse(orderId, "NONE", null, List.of());
        }
        List<InventoryReservation> released = new ArrayList<>();
        for (InventoryReservation reservation : reserved) {
            released.add(releaseOne(reservation, reason));
        }
        return reservationMapper.toResponse(released);
    }

    @Transactional(readOnly = true)
    public ReservationResponse getReservation(UUID reservationId) {
        InventoryReservation reservation = reservationRepository
            .findByPublicId(reservationId)
            .orElseThrow(() -> new ReservationNotActiveException(reservationId));
        return reservationMapper.toResponse(List.of(reservation));
    }

    @Transactional
    public int expireReservations() {
        List<InventoryReservation> expired = reservationRepository
            .findByStatusAndExpiresAtBefore(ReservationStatus.RESERVED, Instant.now());
        int count = 0;
        for (InventoryReservation reservation : expired) {
            releaseOne(reservation, "Reservation expired automatically");
            count++;
        }
        return count;
    }

    private InventoryReservation lock(UUID reservationId) {
        return reservationRepository.findByPublicIdForUpdate(reservationId)
            .orElseThrow(() -> new ReservationNotActiveException(reservationId));
    }

    private void requireReserved(InventoryReservation reservation) {
        if (reservation.getStatus() != ReservationStatus.RESERVED) {
            throw new ReservationNotActiveException(
                reservation.getPublicId(), reservation.getStatus().name());
        }
    }

    private InventoryReservation commitOne(InventoryReservation reservation) {
        if (!reservation.getExpiresAt().isAfter(Instant.now())) {
            throw new ReservationNotActiveException(
                reservation.getPublicId(), "EXPIRED");
        }
        Inventory inventory = inventoryRepository
            .findByIdForUpdate(reservation.getInventory().getId())
            .orElseThrow(() -> new StockNotFoundException(reservation.getInventory().getId()));

        int quantity = reservation.getQuantity();
        inventory.setTotalQuantity(inventory.getTotalQuantity() - quantity);
        inventory.setReservedQuantity(inventory.getReservedQuantity() - quantity);
        inventoryRepository.save(inventory);

        reservation.setStatus(ReservationStatus.COMMITTED);
        reservationRepository.save(reservation);

        movementLedger.record(
            inventory,
            MovementType.STOCK_OUT,
            quantity,
            reservation.getOrderId().toString(),
            null,
            "Reserved stock committed for order",
            null
        );
        return reservation;
    }

    private InventoryReservation releaseOne(InventoryReservation reservation, String reason) {
        Inventory inventory = inventoryRepository
            .findByIdForUpdate(reservation.getInventory().getId())
            .orElseThrow(() -> new StockNotFoundException(reservation.getInventory().getId()));

        int quantity = reservation.getQuantity();
        inventory.setReservedQuantity(inventory.getReservedQuantity() - quantity);
        inventory.setAvailableQuantity(inventory.getAvailableQuantity() + quantity);
        inventoryRepository.save(inventory);

        reservation.setStatus(ReservationStatus.RELEASED);
        reservationRepository.save(reservation);

        movementLedger.record(
            inventory,
            MovementType.RELEASED,
            quantity,
            reservation.getOrderId().toString(),
            null,
            reason,
            null
        );
        lowStockNotifier.checkAndNotify(inventory);
        return reservation;
    }
}
