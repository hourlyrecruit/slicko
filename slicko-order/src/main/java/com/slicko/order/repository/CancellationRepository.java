package com.slicko.order.repository;

import com.slicko.order.entity.CancellationRequest;
import com.slicko.order.enums.CancellationStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface CancellationRepository
    extends JpaRepository<CancellationRequest, Long> {

    Optional<CancellationRequest> findByPublicId(UUID publicId);

    Page<CancellationRequest> findByStatus(
        CancellationStatus status,
        Pageable pageable
    );

    Page<CancellationRequest> findByOrder_Id(
        Long orderId,
        Pageable pageable
    );

    Page<CancellationRequest> findBySellerOrder_Id(
        Long sellerOrderId,
        Pageable pageable
    );

    boolean existsByPublicId(UUID publicId);
}
