package com.slicko.common.error;

/** Success envelope: {"data": {...}, "meta": {"correlationId": "..."}} (PDF s20.1). */
public record ApiResponse<T>(T data, Meta meta) {
    public record Meta(String correlationId, Integer page, Integer size, Long totalElements, Integer totalPages) {
        public Meta(String correlationId) { this(correlationId, null, null, null, null); }
    }
    public static <T> ApiResponse<T> of(T data) {
        return new ApiResponse<>(data, new Meta(org.slf4j.MDC.get(com.slicko.common.error.CorrelationIdFilter.MDC_KEY)));
    }
    public static <T> ApiResponse<T> of(T data, int page, int size, long totalElements, int totalPages) {
        return new ApiResponse<>(data, new Meta(org.slf4j.MDC.get(com.slicko.common.error.CorrelationIdFilter.MDC_KEY), page, size, totalElements, totalPages));
    }
}