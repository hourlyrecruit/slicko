package com.slicko.order.exception;

import com.slicko.common.error.ErrorCode;

public class InvalidTransitionException extends OrderServiceException {

    public InvalidTransitionException(String message) {
        super(ErrorCode.INVALID_STATE_TRANSITION, message);
    }
}
