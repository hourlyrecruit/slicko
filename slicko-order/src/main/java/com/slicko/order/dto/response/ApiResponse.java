package com.slicko.order.dto.response;

public record ApiResponse<T>(
    T data,
    Meta meta
) {

    public record Meta(
        String correlationId
    ) {
    }
}
