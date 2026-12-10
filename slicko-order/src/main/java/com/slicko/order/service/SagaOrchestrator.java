package com.slicko.order.service;

import com.slicko.order.entity.SagaState;
import com.slicko.order.enums.SagaStatus;
import com.slicko.order.enums.SagaStep;
import com.slicko.order.repository.SagaRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class SagaOrchestrator {

    private final SagaRepository sagaRepository;
    private final SagaOperations sagaOperations;

    public void execute(UUID sagaId) {
        SagaState saga = getSaga(sagaId);

        try {
            if (saga.getCurrentStep() == SagaStep.ORDER_WRITTEN) {
                sagaOperations.reserveInventory(sagaId);
                updateStep(sagaId, SagaStep.INVENTORY_RESERVED);
            }

            saga = getSaga(sagaId);

            if (saga.getCurrentStep() == SagaStep.INVENTORY_RESERVED) {
                sagaOperations.createPayment(sagaId);
                updateStep(sagaId, SagaStep.PAYMENT_CREATED);
            }

            saga = getSaga(sagaId);

            if (saga.getCurrentStep() == SagaStep.PAYMENT_CREATED) {
                updateStep(sagaId, SagaStep.AWAITING_PAYMENT);
            }

        } catch (Exception exception) {
            log.error(
                "Checkout saga failed. sagaId={}",
                sagaId,
                exception
            );

            compensate(sagaId, exception.getMessage());
            throw exception;
        }
    }

    public void recoverPendingSagas() {
        List<SagaState> pendingSagas =
            sagaRepository.findByStatusInOrderByUpdatedAtAsc(
                List.of(SagaStatus.STARTED, SagaStatus.IN_PROGRESS)
            );

        for (SagaState saga : pendingSagas) {
            try {
                execute(saga.getSagaId());
            } catch (Exception exception) {
                log.error(
                    "Saga recovery failed. sagaId={}",
                    saga.getSagaId(),
                    exception
                );
            }
        }
    }

    public void compensate(UUID sagaId, String reason) {
        SagaState saga = getSaga(sagaId);

        if (saga.getCurrentStep() == SagaStep.COMPENSATED) {
            return;
        }

        updateCompensating(sagaId, reason);

        try {
            if (saga.getCurrentStep() == SagaStep.INVENTORY_RESERVED
                || saga.getCurrentStep() == SagaStep.PAYMENT_CREATED
                || saga.getCurrentStep() == SagaStep.AWAITING_PAYMENT) {

                sagaOperations.releaseInventory(sagaId);
            }

            sagaOperations.markCheckoutFailed(sagaId, reason);
            updateCompensated(sagaId);

        } catch (Exception exception) {
            log.error(
                "Saga compensation failed. sagaId={}",
                sagaId,
                exception
            );
            throw exception;
        }
    }

    private SagaState getSaga(UUID sagaId) {
        return sagaRepository.findBySagaId(sagaId)
            .orElseThrow(() ->
                new IllegalArgumentException(
                    "Saga not found: " + sagaId
                )
            );
    }

    @Transactional
    protected void updateStep(UUID sagaId, SagaStep step) {
        SagaState saga = getSaga(sagaId);
        saga.setCurrentStep(step);
        saga.setStatus(
            step == SagaStep.AWAITING_PAYMENT
                ? SagaStatus.COMPLETED
                : SagaStatus.IN_PROGRESS
        );
        saga.setUpdatedAt(Instant.now());

        if (step == SagaStep.AWAITING_PAYMENT) {
            saga.setCompletedAt(Instant.now());
        }

        sagaRepository.save(saga);
    }

    @Transactional
    protected void updateCompensating(UUID sagaId, String reason) {
        SagaState saga = getSaga(sagaId);
        saga.setCurrentStep(SagaStep.COMPENSATING);
        saga.setStatus(SagaStatus.COMPENSATING);
        saga.setLastError(reason);
        saga.setUpdatedAt(Instant.now());
        sagaRepository.save(saga);
    }

    @Transactional
    protected void updateCompensated(UUID sagaId) {
        SagaState saga = getSaga(sagaId);
        saga.setCurrentStep(SagaStep.COMPENSATED);
        saga.setStatus(SagaStatus.COMPENSATED);
        saga.setCompletedAt(Instant.now());
        saga.setUpdatedAt(Instant.now());
        sagaRepository.save(saga);
    }
}
