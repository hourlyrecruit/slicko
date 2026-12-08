package com.slicko.common.error;

public class ConflictException extends SlickoException {
    public ConflictException(String message) { super(ErrorCode.CONFLICT, message); }
}
