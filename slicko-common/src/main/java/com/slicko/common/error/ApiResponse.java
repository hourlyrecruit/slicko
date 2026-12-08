package com.slicko.common.error;

/** Success envelope: {"data": {...}, "meta": {"correlationId": "..."}} (PDF s20.1). */
public record ApiResponse<T>(T data, Meta meta) {
    public record Meta(String correlationId) {}
    public static <T> ApiResponse<T> of(T data) {
        return new ApiResponse<>(data, new Meta(org.slf4j.MDC.get("correlationId")));
    }
}
