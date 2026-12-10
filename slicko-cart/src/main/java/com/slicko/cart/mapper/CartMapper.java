
package com.slicko.cart.mapper;

import com.slicko.cart.dto.response.CartItemResponse;
import com.slicko.cart.dto.response.CartResponse;
import com.slicko.cart.entity.Cart;
import com.slicko.cart.entity.CartItem;
import com.slicko.cart.enums.ValidationStatus;

import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class CartMapper {

    public CartResponse toResponse(Cart cart) {

        List<CartItemResponse> lines = cart.getItems()
            .stream()
            .map(this::toItemResponse)
            .toList();

        boolean checkoutAllowed = lines.stream()
            .allMatch(this::allowsCheckout);

        return new CartResponse(
            cart.getPublicId(),
            cart.getCurrency(),
            cart.getItemCount(),
            cart.getSubtotalPaise(),
            checkoutAllowed,
            cart.getLastValidatedAt(),
            lines
        );
    }

    public CartItemResponse toItemResponse(CartItem item) {

        return new CartItemResponse(
            item.getSku(),
            item.getProductId(),
            item.getProductNameCached(),
            item.getVariantNameCached(),
            item.getSellerId(),
            null,
            item.getImageKeyCached(),
            item.getQuantity(),
            item.getUnitPricePaise(),
            item.getMrpPaise(),
            item.getLineTotalPaise(),
            item.getAvailabilityStatus(),
            item.getValidationStatus(),
            item.getPriceCapturedAt()
        );
    }

    private boolean allowsCheckout(CartItemResponse item) {

        return item.validationStatus() == ValidationStatus.VALID;
    }
}
