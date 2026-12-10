package com.slicko.order.service;

import com.slicko.order.dto.request.CheckoutLineRequest;
import com.slicko.order.dto.request.CheckoutRequest;
import com.slicko.order.exception.CheckoutException;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CheckoutValidatorTest {
    private final CheckoutValidator validator = new CheckoutValidator();
    private final UUID addressId = UUID.randomUUID();
    private final UUID sellerId = UUID.randomUUID();

    @Test
    void acceptsValidUniqueLines() {
        var request = new CheckoutRequest(
            addressId,
            List.of(
                new CheckoutLineRequest("SKU-1", 1, sellerId),
                new CheckoutLineRequest("SKU-2", 10, sellerId)),
            CheckoutRequest.PaymentMethod.RAZORPAY);

        assertDoesNotThrow(() -> validator.validate(request));
    }

    @Test
    void rejectsDuplicateSkus() {
        var request = new CheckoutRequest(
            addressId,
            List.of(
                new CheckoutLineRequest("SKU-1", 1, sellerId),
                new CheckoutLineRequest("SKU-1", 2, sellerId)),
            CheckoutRequest.PaymentMethod.RAZORPAY);

        assertThrows(CheckoutException.class, () -> validator.validate(request));
    }

    @Test
    void rejectsMissingQuantityAndSeller() {
        var missingQuantity = new CheckoutRequest(
            addressId,
            List.of(new CheckoutLineRequest("SKU-1", null, sellerId)),
            CheckoutRequest.PaymentMethod.RAZORPAY);
        var missingSeller = new CheckoutRequest(
            addressId,
            List.of(new CheckoutLineRequest("SKU-1", 1, null)),
            CheckoutRequest.PaymentMethod.RAZORPAY);

        assertThrows(CheckoutException.class, () -> validator.validate(missingQuantity));
        assertThrows(CheckoutException.class, () -> validator.validate(missingSeller));
    }
}
