package com.slicko.gateway.filter;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/** Access log: one line per request (method, path, status, duration, correlation id, user id). */
@Component
public class AccessLogGlobalFilter implements GlobalFilter, Ordered {

    private static final Logger log = LoggerFactory.getLogger("slicko.gateway.access");

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        long start = System.currentTimeMillis();
        String cid = exchange.getRequest().getHeaders().getFirst(CorrelationIdGlobalFilter.HEADER);
        String method = exchange.getRequest().getMethod().name();
        String path = exchange.getRequest().getPath().value();
        return chain.filter(exchange).doFinally(sig -> {
            int status = exchange.getResponse().getStatusCode() == null
                    ? 0 : exchange.getResponse().getStatusCode().value();
            long dur = System.currentTimeMillis() - start;
            String user = "anonymous";
            try {
                String auth = exchange.getRequest().getHeaders().getFirst("Authorization");
                if (auth != null && auth.startsWith("Bearer ")) {
                    String[] parts = auth.substring(7).split("\\.");
                    if (parts.length >= 2) {
                        String json = new String(java.util.Base64.getUrlDecoder().decode(parts[1]));
                        int i = json.indexOf("\"sub\"");
                        if (i >= 0) {
                            int c = json.indexOf(':', i);
                            int q = json.indexOf('"', c + 1);
                            int q2 = json.indexOf('"', q + 1);
                            if (q >= 0 && q2 > q) user = json.substring(q + 1, q2);
                        }
                    }
                }
            } catch (Exception ignored) { }
            log.info("method={} path={} status={} durationMs={} correlationId={} userId={}",
                    method, path, status, dur, cid, user);
        });
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 20;
    }
}