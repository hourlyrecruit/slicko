package com.slicko.common.error;

public class InsufficientStockException extends SlickoException {
    public InsufficientStockException(String message) { super(ErrorCode.INSUFFICIENT_STOCK, message); }
}
