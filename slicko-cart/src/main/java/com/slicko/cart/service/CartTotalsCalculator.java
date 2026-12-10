package com.slicko.cart.service;

import com.slicko.cart.entity.Cart;
import com.slicko.cart.entity.CartItem;
import org.springframework.stereotype.Component;

@Component
public class CartTotalsCalculator {

    public void recalculate(Cart cart) {

        if (cart == null) {
            throw new IllegalArgumentException(
                "Cart cannot be null"
            );
        }

        long subtotal = 0L;
        int lineCount = 0;

        for (CartItem item : cart.getItems()) {

            long lineTotal = item.getLineTotalPaise();

            subtotal = Math.addExact(subtotal, lineTotal);

            lineCount++;
        }

        cart.setItemCount(lineCount);
        cart.setSubtotalPaise(subtotal);
    }
}
