package com.slicko.payment.scheduler;

import com.slicko.payment.service.PaymentManagementService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class PaymentExpiryJob {
    private final PaymentManagementService service;

    public PaymentExpiryJob(PaymentManagementService service) {
        this.service = service;
    }

    @Scheduled(fixedDelayString = "${slicko.payment.expiry.poll-interval-ms:30000}")
    public void expire() {
        service.expireStalePayments();
    }
}
