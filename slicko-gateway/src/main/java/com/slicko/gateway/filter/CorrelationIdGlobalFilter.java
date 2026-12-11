package com.slicko.gateway.filter;

import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.core.Ordered;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

@Component
public class CorrelationIdGlobalFilter implements WebFilter, Ordered {

    public static final String HEADER = "X-Correlation-Id";
    private static final Pattern SAFE = Pattern.compile("^[A-Za-z0-9-]{8,64}$");

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        String id = exchange.getRequest().getHeaders().getFirst(HEADER);
        if (id == null || id.isBlank() || !SAFE.matcher(id).matches()) {
            id = UUID.randomUUID().toString();
        }
        final String cid = id;
        ServerHttpRequest request = exchange.getRequest().mutate()
                .headers(h -> {
                    h.set(HEADER, cid);
                    h.remove("X-Internal-Token");
                    h.remove("X-Internal-Service-Token");
                    h.remove("X-User-Id");
                    h.remove("X-Caller-Service");
                }).build();
        exchange.getResponse().getHeaders().set(HEADER, cid);
        return chain.filter(exchange.mutate().request(request).build());
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }
}