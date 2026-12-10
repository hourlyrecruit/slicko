package com.slicko.order.service;

import com.slicko.order.dto.request.CheckoutLineRequest;
import com.slicko.order.dto.request.CheckoutRequest;
import com.slicko.order.exception.CheckoutException;

import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Component
public class CheckoutValidator {

    public void validate(CheckoutRequest request) {

        if (request == null) {
            throw CheckoutException.validation(
                "Checkout request cannot be empty"
            );
        }

        if (request.addressId() == null) {
            throw CheckoutException.validation(
                "Address ID is required"
            );
        }

        List<CheckoutLineRequest> lines = request.lines();

        if (lines == null || lines.isEmpty()) {
            throw CheckoutException.validation(
                "At least one checkout line is required"
            );
        }

        if (lines.size() > 50) {
            throw CheckoutException.validation(
                "Maximum 50 checkout lines are allowed"
            );
        }

        Set<String> uniqueSkus = new HashSet<>();

        for (CheckoutLineRequest line : lines) {

            if (line == null) {
                throw CheckoutException.validation(
                    "Checkout line cannot be empty"
                );
            }

            if (line.sku() == null || line.sku().isBlank()) {
                throw CheckoutException.validation(
                    "SKU is required"
                );
            }

            if (line.sku().length() > 64) {
                throw CheckoutException.validation(
                    "SKU exceeds the permitted length"
                );
            }

            if (line.quantity() == null || line.quantity() < 1 || line.quantity() > 10) {
                throw CheckoutException.validation(
                    "Quantity must be between 1 and 10 for SKU: "
                        + line.sku()
                );
            }

            if (line.sellerId() == null) {
                throw CheckoutException.validation(
                    "Seller ID is required for SKU: " + line.sku()
                );
            }

            if (!uniqueSkus.add(line.sku())) {
                throw CheckoutException.validation(
                    "Duplicate SKU is not allowed: " + line.sku()
                );
            }
        }
    }
}
