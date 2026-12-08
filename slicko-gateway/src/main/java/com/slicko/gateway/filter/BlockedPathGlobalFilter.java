package com.slicko.gateway.filter;

import tools.jackson.databind.ObjectMapper;
import com.slicko.gateway.error.GatewayError;
import java.time.Instant;
import java.util.List;
import org.springframework.core.Ordered;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

@Component
public class BlockedPathGlobalFilter implements WebFilter, Ordered {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        String path = exchange.getRequest().getPath().value();
        if (!isBlocked(path)) {
            return chain.filter(exchange);
        }
        String cid = exchange.getRequest().getHeaders().getFirst(CorrelationIdGlobalFilter.HEADER);
        if (cid == null) cid = "";
        GatewayError body = new GatewayError(Instant.now(), 404, "NOT_FOUND", "Not found", path, cid, List.of());
        exchange.getResponse().setStatusCode(HttpStatus.NOT_FOUND);
        exchange.getResponse().getHeaders().setContentType(MediaType.APPLICATION_JSON);
        byte[] bytes;
        try {
            bytes = objectMapper.writeValueAsBytes(body);
        } catch (Exception e) {
            bytes = ("{\"status\":404,\"code\":\"NOT_FOUND\"}").getBytes();
        }
        return exchange.getResponse().writeWith(
                Mono.just(exchange.getResponse().bufferFactory().wrap(bytes)));
    }

    private boolean isBlocked(String path) {
        if (path.startsWith("/internal/")) return true;
        if (path.startsWith("/actuator/")) return true;
        if (path.startsWith("/api/v0/")) return true;
        if (path.startsWith("/api/") && !path.startsWith("/api/v1/")) return true;
        if (path.startsWith("/api/v1/") && path.contains("/actuator/")) return true;
        if (path.startsWith("/api/v1/webhooks/") && !path.equals("/api/v1/webhooks/razorpay")) return true;
        if (path.equals("/api/v1/webhooks")) return true;
        return false;
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 1;
    }
}