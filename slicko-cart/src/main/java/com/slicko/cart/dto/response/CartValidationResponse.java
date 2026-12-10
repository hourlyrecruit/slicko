package com.slicko.cart.dto.response;

import com.slicko.cart.enums.ValidationStatus;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record CartValidationResponse(

    UUID cartId,

    Boolean checkoutAllowed,

    List<ValidationLineResponse> lines,

    List<String> blockingReasons,

    Instant validatedAt

) {

    public record ValidationLineResponse(

        String sku,

        ValidationStatus validationStatus,

        Long previousPricePaise,

        Long currentPricePaise

    ) {
    }
}
