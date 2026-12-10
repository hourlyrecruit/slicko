
package com.slicko.cart.dto.response;

import java.time.Instant;
import java.util.UUID;

public record WishlistItemResponse(
    UUID wishlistItemId,
    String sku,
    String note,
    Instant createdAt
) {
}
