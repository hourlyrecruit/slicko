package com.slicko.gateway.error;

import java.time.Instant;
import java.util.List;

/** Standard error body for gateway-originated failures (mirrors slicko-common ApiError). */
public record GatewayError(Instant timestamp, int status, String code, String message, String path,
                           String correlationId, List<FieldIssue> errors) {
    public record FieldIssue(String field, String message) {}
}