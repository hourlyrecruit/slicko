package com.slicko.gateway.filter;

import java.util.UUID;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/** Creates X-Correlation-Id if absent and strips spoofed internal headers (PDF s22.2). */
@Component
public class CorrelationIdGlobalFilter implements GlobalFilter, Ordered {
    public static final String HEADER = "X-Correlation-Id";

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String id = exchange.getRequest().getHeaders().getFirst(HEADER);
        if (id == null || id.isBlank()) id = UUID.randomUUID().toString();
        final String cid = id;
        var request = exchange.getRequest().mutate()
                .headers(h -> {
                    h.set(HEADER, cid);
                    h.remove("X-Internal-Token");   // never trust client-supplied internal headers
                    h.remove("X-User-Id");
                }).build();
        exchange.getResponse().getHeaders().set(HEADER, cid);
        return chain.filter(exchange.mutate().request(request).build());
    }
    @Override public int getOrder() { return Ordered.HIGHEST_PRECEDENCE; }
}
