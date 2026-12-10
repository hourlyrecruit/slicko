package com.slicko.order.repository;

import com.slicko.order.entity.ReturnRequest;
import com.slicko.order.enums.ReturnStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ReturnRepository extends JpaRepository<ReturnRequest, Long> {

    Optional<ReturnRequest> findByPublicId(UUID publicId);

    Page<ReturnRequest> findByStatus(
        ReturnStatus status,
        Pageable pageable
    );

    List<ReturnRequest> findByOrderItem_IdAndStatusIn(
        Long orderItemId,
        Collection<ReturnStatus> statuses
    );

    boolean existsByOrderItem_IdAndStatusIn(
        Long orderItemId,
        Collection<ReturnStatus> statuses
    );
}
