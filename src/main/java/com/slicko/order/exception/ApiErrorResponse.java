package com.slicko.order.exception;

import java.time.Instant;
import java.util.List;

public record ApiErrorResponse(
    ErrorDetail error,
    Meta meta
) {

    public record ErrorDetail(
        String code,
        String message,
        List<String> details
    ) {
    }

    public record Meta(
        String correlationId,
        Instant timestamp
    ) {
    }
}
