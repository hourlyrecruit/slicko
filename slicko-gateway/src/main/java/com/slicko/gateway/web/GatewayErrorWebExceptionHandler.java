package com.slicko.gateway.web;

import tools.jackson.databind.ObjectMapper;
import com.slicko.gateway.error.GatewayError;
import java.net.ConnectException;
import java.time.Instant;
import java.util.List;
import org.springframework.boot.webflux.error.ErrorWebExceptionHandler;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import com.slicko.gateway.filter.CorrelationIdGlobalFilter;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

@Component
@Order(-2)
public class GatewayErrorWebExceptionHandler implements ErrorWebExceptionHandler {

    @Override
    public Mono<Void> handle(ServerWebExchange exchange, Throwable ex) {
        HttpStatus status;
        String code;
        String message;
        if (ex instanceof ResponseStatusException rse) {
            status = HttpStatus.resolve(rse.getStatusCode().value());
            if (status == null) status = HttpStatus.INTERNAL_SERVER_ERROR;
            code = status == HttpStatus.NOT_FOUND ? "NOT_FOUND"
                    : status == HttpStatus.UNAUTHORIZED ? "UNAUTHENTICATED"
                    : status == HttpStatus.FORBIDDEN ? "FORBIDDEN"
                    : status == HttpStatus.TOO_MANY_REQUESTS ? "RATE_LIMIT_EXCEEDED"
                    : status == HttpStatus.PAYLOAD_TOO_LARGE ? "PAYLOAD_TOO_LARGE"
                    : "ERROR";
            message = rse.getReason() == null ? status.getReasonPhrase() : rse.getReason();
        } else if (ex instanceof java.util.concurrent.TimeoutException
                || ex instanceof org.springframework.web.server.ResponseStatusException
                || (ex.getMessage() != null && ex.getMessage().toLowerCase().contains("timeout"))) {
            status = HttpStatus.GATEWAY_TIMEOUT;
            code = "UPSTREAM_TIMEOUT";
            message = "Upstream timed out";
        } else if (ex instanceof ConnectException
                || (ex.getMessage() != null && ex.getMessage().toLowerCase().contains("connection refused"))) {
            status = HttpStatus.SERVICE_UNAVAILABLE;
            code = "UPSTREAM_UNAVAILABLE";
            message = "Service temporarily unavailable";
        } else if (ex instanceof org.springframework.core.io.buffer.DataBufferLimitException) {
            status = HttpStatus.PAYLOAD_TOO_LARGE;
            code = "PAYLOAD_TOO_LARGE";
            message = "Request body too large";
        } else {
            status = HttpStatus.INTERNAL_SERVER_ERROR;
            code = "INTERNAL_ERROR";
            message = "Unexpected error";
        }
        String path = exchange.getRequest().getPath().value();
        String cid = exchange.getRequest().getHeaders().getFirst(CorrelationIdGlobalFilter.HEADER);
        if (cid == null) cid = "";
        GatewayError body = new GatewayError(Instant.now(), status.value(), code, message, path, cid, List.of());
        exchange.getResponse().setStatusCode(status);
        exchange.getResponse().getHeaders().setContentType(MediaType.APPLICATION_JSON);
        byte[] bytes;
        try {
            bytes = new ObjectMapper().writeValueAsBytes(body);
        } catch (Exception e) {
            bytes = ("{\"status\":" + status.value() + ",\"code\":\"" + code + "\"}").getBytes();
        }
        DataBuffer buf = exchange.getResponse().bufferFactory().wrap(bytes);
        return exchange.getResponse().writeWith(Mono.just(buf));
    }
}