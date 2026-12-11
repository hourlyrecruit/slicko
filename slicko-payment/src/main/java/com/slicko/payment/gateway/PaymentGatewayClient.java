package com.slicko.payment.gateway;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;

/**
 * Contract for the payment gateway calls the service makes. The real Razorpay
 * client implements this interface. The local stub implements it too, but only
 * runs when stub mode is switched on.
 */
public interface PaymentGatewayClient {

    JsonNode createOrder(long amountPaise, String currency, String receipt,
                         String idempotencyKey, Instant expiresAt);

    JsonNode getPayment(String paymentId);

    JsonNode refund(String paymentId, long amountPaise, String idempotencyKey, String reason);
}
