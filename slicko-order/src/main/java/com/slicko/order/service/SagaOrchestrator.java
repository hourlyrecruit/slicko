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
                List.of(SagaStatus.STARTED, SagaStatus.IN_PROGRESS, SagaStatus.COMPENSATING)
            );

        // Do not touch a saga that a live checkout is still working on. The
        // recovery run and the request run at the same time; re-executing a
        // saga in flight reserves the same lines a second time, and the
        // resulting 409 compensates a healthy order.
        Instant inFlightCutoff = Instant.now().minusSeconds(120);
        for (SagaState saga : pendingSagas) {
            if (saga.getUpdatedAt() != null && saga.getUpdatedAt().isAfter(inFlightCutoff)) {
                log.debug("Skipping recently updated saga {}", saga.getSagaId());
                continue;
            }
            try {
                if (saga.getStatus() == SagaStatus.COMPENSATING
                    || saga.getCurrentStep() == SagaStep.COMPENSATING) {
                    // A failed compensation is retried: release by order is idempotent.
                    compensate(saga.getSagaId(), saga.getLastError());
                } else {
                    execute(saga.getSagaId());
                }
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

        SagaStep stepBefore = getSaga(sagaId).getCurrentStep();

        try {
            // Release by order is safe on retry, and covers a reserve whose
            // response was lost before the step was recorded. It must also run
            // when compensate() is retried from the COMPENSATING step itself.
            if (stepBefore == SagaStep.INVENTORY_RESERVED
                || stepBefore == SagaStep.PAYMENT_CREATED
                || stepBefore == SagaStep.AWAITING_PAYMENT
                || stepBefore == SagaStep.COMPENSATING) {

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
