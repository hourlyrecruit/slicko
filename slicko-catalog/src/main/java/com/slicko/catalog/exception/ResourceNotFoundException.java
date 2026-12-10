package com.slicko.catalog.exception;

import com.slicko.common.error.NotFoundException;

public class ResourceNotFoundException extends NotFoundException {
    public ResourceNotFoundException(String message) {
        super(message);
    }
}
