
package com.slicko.cart.dto.response;

import java.util.List;
import java.util.UUID;

public record WishlistResponse(
    UUID customerAuthUserId,
    Integer totalItems,
    List<WishlistItemResponse> items
) {
}
