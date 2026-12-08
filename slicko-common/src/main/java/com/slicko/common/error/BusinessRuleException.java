package com.slicko.common.error;

public class BusinessRuleException extends SlickoException {
    public BusinessRuleException(String message) { super(ErrorCode.VALIDATION_FAILED, message); }
}
