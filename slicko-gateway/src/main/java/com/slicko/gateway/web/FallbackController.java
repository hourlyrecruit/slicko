package com.slicko.gateway.web;

import java.time.Instant;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

/** Circuit-breaker fallback: 503 with the standard error body (PDF s16/s20.1). */
@RestController
public class FallbackController {
    @RequestMapping("/fallback")
    public Mono<ResponseEntity<Map<String, Object>>> fallback() {
        return Mono.just(ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of(
            "timestamp", Instant.now().toString(), "status", 503, "code", "UPSTREAM_UNAVAILABLE",
            "message", "Service temporarily unavailable")));
    }
}
