package com.slicko.gateway.web;

import com.slicko.gateway.filter.CorrelationIdGlobalFilter;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

@RestController
public class FallbackController {

    @RequestMapping("/fallback")
    public Mono<ResponseEntity<Map<String, Object>>> fallback(ServerWebExchange exchange) {
        String cid = exchange.getRequest().getHeaders().getFirst(CorrelationIdGlobalFilter.HEADER);
        if (cid == null) cid = "";
        String path = exchange.getRequest().getPath().value();
        Map<String, Object> body = Map.of(
                "timestamp", Instant.now().toString(),
                "status", 503,
                "code", "UPSTREAM_UNAVAILABLE",
                "message", "Service temporarily unavailable",
                "path", path,
                "correlationId", cid,
                "errors", List.of());
        return Mono.just(ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .contentType(MediaType.APPLICATION_JSON).body(body));
    }
}