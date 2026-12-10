package com.slicko.payment.scheduler;

import com.slicko.payment.service.PaymentManagementService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class PaymentReconciliationJob {
    private final PaymentManagementService service;

    public PaymentReconciliationJob(PaymentManagementService service) {
        this.service = service;
    }

    @Scheduled(fixedDelayString = "${slicko.payment.reconciliation.poll-interval-ms:60000}")
    public void reconcile() {
        service.reconcileUnconfirmedCaptures();
    }
}
