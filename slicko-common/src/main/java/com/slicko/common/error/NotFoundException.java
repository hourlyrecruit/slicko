package com.slicko.common.error;

public class NotFoundException extends SlickoException {
    public NotFoundException(String message) { super(ErrorCode.NOT_FOUND, message); }
}
