package com.slicko.order.repository;

import com.slicko.order.entity.SagaState;
import com.slicko.order.enums.SagaStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SagaRepository extends JpaRepository<SagaState, Long> {

    Optional<SagaState> findBySagaId(UUID sagaId);

    Optional<SagaState> findByOrderId(UUID orderId);

    List<SagaState> findByStatusIn(Collection<SagaStatus> statuses);

    Page<SagaState> findByStatusIn(
        Collection<SagaStatus> statuses,
        Pageable pageable
    );


    List<SagaState> findByStatusInOrderByUpdatedAtAsc(
        List<SagaStatus> statuses
    );

    boolean existsBySagaId(UUID sagaId);
}
