package com.slicko.common.error;

import java.util.List;

/** Base for all domain exceptions mapped by GlobalExceptionHandler. */
public class SlickoException extends RuntimeException {
    private final ErrorCode code;
    private final transient List<ApiError.FieldIssue> issues;
    public SlickoException(ErrorCode code, String message) { this(code, message, List.of()); }
    public SlickoException(ErrorCode code, String message, List<ApiError.FieldIssue> issues) {
        super(message); this.code = code; this.issues = issues;
    }
    public ErrorCode code() { return code; }
    public List<ApiError.FieldIssue> issues() { return issues; }
}
