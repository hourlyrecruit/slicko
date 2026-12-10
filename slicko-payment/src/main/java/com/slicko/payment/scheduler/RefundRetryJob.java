package com.slicko.payment.scheduler;

import com.slicko.payment.service.PaymentManagementService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class RefundRetryJob {
    private final PaymentManagementService service;

    public RefundRetryJob(PaymentManagementService service) {
        this.service = service;
    }

    @Scheduled(fixedDelayString = "${slicko.payment.refunds.retry-poll-interval-ms:30000}")
    public void retry() {
        service.retryFailedRefunds();
    }
}
