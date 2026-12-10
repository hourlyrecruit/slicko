package com.slicko.order.dto.request;

import com.slicko.order.enums.SellerOrderStatus;
import jakarta.validation.constraints.NotNull;

public record SellerStatusRequest(

    @NotNull(message = "Seller order status is required")
    SellerOrderStatus status,

    String note

) {
}
