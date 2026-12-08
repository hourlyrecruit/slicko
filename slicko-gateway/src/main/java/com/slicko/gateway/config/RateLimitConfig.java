package com.slicko.gateway.config;

import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import reactor.core.publisher.Mono;

@Configuration
public class RateLimitConfig {
    /** Key = authenticated user if present else client IP. (Proposed limits: public 120/min/IP, authed 300/min/user). */
    @Bean
    KeyResolver ipKeyResolver() {
        return exchange -> {
            String auth = exchange.getRequest().getHeaders().getFirst("Authorization");
            var addr = exchange.getRequest().getRemoteAddress();
            String ip = addr == null ? "unknown" : addr.getAddress().getHostAddress();
            return Mono.just(auth != null ? "tok:" + Integer.toHexString(auth.hashCode()) : "ip:" + ip);
        };
    }
}
