package com.slicko.order.exception;

import org.springframework.http.HttpStatus;

public class ResourceNotFoundException extends OrderServiceException {

    public ResourceNotFoundException(String message) {
        super(
            ErrorCode.RESOURCE_NOT_FOUND,
            message,
            HttpStatus.NOT_FOUND
        );
    }
}
