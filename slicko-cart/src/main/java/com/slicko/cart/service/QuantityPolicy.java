package com.slicko.cart.service;

import com.slicko.common.error.BusinessRuleException;
import org.springframework.stereotype.Component;

@Component
public class QuantityPolicy {

    public static final int MIN_QUANTITY = 1;
    public static final int MAX_QUANTITY = 10;
    public static final int MAX_CART_LINES = 50;

    public void validateQuantity(Integer quantity) {

        if (quantity == null) {
            throw new BusinessRuleException(
                "Quantity is required"
            );
        }

        if (quantity < MIN_QUANTITY || quantity > MAX_QUANTITY) {
            throw new BusinessRuleException(
                "Quantity must be between 1 and 10"
            );
        }
    }

    public int mergeQuantity(
        int existingQuantity,
        int requestedQuantity
    ) {

        validateQuantity(requestedQuantity);

        int total = existingQuantity + requestedQuantity;

        if (total > MAX_QUANTITY) {
            throw new BusinessRuleException(
                "Maximum quantity of 10 exceeded for this SKU"
            );
        }

        return total;
    }

    public void validateNewLineLimit(int currentLineCount) {

        if (currentLineCount >= MAX_CART_LINES) {
            throw new BusinessRuleException(
                "Cart cannot contain more than 50 lines"
            );
        }
    }
}
