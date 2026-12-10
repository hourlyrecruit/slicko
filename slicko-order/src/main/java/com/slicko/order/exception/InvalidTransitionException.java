package com.slicko.order.exception;

import org.springframework.http.HttpStatus;

public class InvalidTransitionException extends OrderServiceException {

    public InvalidTransitionException(String message) {
        super(
            ErrorCode.INVALID_STATE_TRANSITION,
            message,
            HttpStatus.CONFLICT
        );
    }
}
