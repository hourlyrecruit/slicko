package com.slicko.order.exception;

import com.slicko.common.error.ErrorCode;

public class ResourceNotFoundException extends OrderServiceException {

    public ResourceNotFoundException(String message) {
        super(ErrorCode.NOT_FOUND, message);
    }
}
