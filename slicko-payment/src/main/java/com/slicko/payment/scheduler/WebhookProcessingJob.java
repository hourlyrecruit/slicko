package com.slicko.payment.scheduler;

import com.slicko.payment.config.PaymentProperties;
import com.slicko.payment.service.PaymentManagementService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class WebhookProcessingJob {
    private final PaymentManagementService service;

    public WebhookProcessingJob(PaymentManagementService service, PaymentProperties properties) {
        this.service = service;
    }

    @Scheduled(fixedDelayString = "${slicko.payment.webhooks.poll-interval-ms:1000}")
    public void process() {
        service.processPendingWebhookEvents();
    }
}
