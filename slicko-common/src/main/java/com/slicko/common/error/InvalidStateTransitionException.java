package com.slicko.common.error;

public class InvalidStateTransitionException extends SlickoException {
    public InvalidStateTransitionException(String message) { super(ErrorCode.INVALID_STATE_TRANSITION, message); }
}
