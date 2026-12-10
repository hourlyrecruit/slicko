package com.slicko.payment.controller;

import com.slicko.payment.service.PaymentManagementService;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/webhooks/razorpay")
public class RazorpayWebhookController {
    private final PaymentManagementService service;

    public RazorpayWebhookController(PaymentManagementService service) {
        this.service = service;
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Map<String, String>> accept(
        @RequestHeader(value = "X-Razorpay-Event-Id", required = false) String eventId,
        @RequestHeader(value = "X-Razorpay-Signature", required = false) String signature,
        @RequestBody byte[] rawBody
    ) {
        service.ingestWebhook(eventId, signature, rawBody);
        return ResponseEntity.ok(Map.of("status", "accepted"));
    }
}
