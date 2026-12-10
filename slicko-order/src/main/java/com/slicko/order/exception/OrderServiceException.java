package com.slicko.order.exception;

import com.slicko.common.error.ErrorCode;
import com.slicko.common.error.SlickoException;

public class OrderServiceException extends SlickoException {

    public OrderServiceException(ErrorCode errorCode, String message) {
        super(errorCode, message);
    }
}
