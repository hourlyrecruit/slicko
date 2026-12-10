package com.slicko.catalog.exception;

import com.slicko.common.error.BusinessRuleException;

public class BadRequestException extends BusinessRuleException {
    public BadRequestException(String message) {
        super(message);
    }
}
