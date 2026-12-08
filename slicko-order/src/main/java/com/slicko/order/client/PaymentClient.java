package com.slicko.order.client;

import org.springframework.cloud.openfeign.FeignClient;

/**
 * Typed REST client to slicko-payment for creating the payment context of a checkout.
 * Resolved by static URL (PD-34). TODO: declare methods per the payment service's API contract.
 * POSTs here carry an idempotency key: never retry automatically without one.
 */
@FeignClient(name = "slicko-payment", url = "${slicko.services.payment-url:http://localhost:8088}")
public interface PaymentClient {
}
