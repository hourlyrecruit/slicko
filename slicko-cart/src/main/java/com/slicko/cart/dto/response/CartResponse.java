package com.slicko.cart.dto.response;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record CartResponse(

    UUID cartId,

    String currency,

    Integer itemCount,

    Long subtotalPaise,

    Boolean checkoutAllowed,

    Instant lastValidatedAt,

    List<CartItemResponse> lines

) {
}
