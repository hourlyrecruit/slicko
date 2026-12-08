package com.slicko.common.error;

import java.time.Instant;
import java.util.List;

/** Standard error body (PDF s20.1). Never leak internals; INTERNAL_ERROR carries correlationId only. */
public record ApiError(Instant timestamp, int status, String code, String message, String path,
                       String correlationId, List<FieldIssue> errors) {
    public record FieldIssue(String field, String message) {}
}
