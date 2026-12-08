package com.slicko.common.error;

public class UpstreamUnavailableException extends SlickoException {
    public UpstreamUnavailableException(String message) { super(ErrorCode.UPSTREAM_UNAVAILABLE, message); }
}
