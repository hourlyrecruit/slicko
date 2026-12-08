package com.slicko.gateway.config;

import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import reactor.core.publisher.Mono;

@Configuration
public class RateLimitConfig {

    @Bean
    public KeyResolver ipKeyResolver() {
        return exchange -> {
            String auth = exchange.getRequest().getHeaders().getFirst("Authorization");
            if (auth != null && auth.startsWith("Bearer ")) {
                try {
                    String[] parts = auth.substring(7).split("\\.");
                    if (parts.length >= 2) {
                        String json = new String(java.util.Base64.getUrlDecoder().decode(parts[1]));
                        int i = json.indexOf("\"sub\"");
                        if (i >= 0) {
                            int c = json.indexOf(':', i);
                            int q = json.indexOf('"', c + 1);
                            int q2 = json.indexOf('"', q + 1);
                            if (q >= 0 && q2 > q) {
                                return Mono.just("user:" + json.substring(q + 1, q2));
                            }
                        }
                    }
                } catch (Exception ignored) { }
            }
            var addr = exchange.getRequest().getRemoteAddress();
            String ip = addr == null ? "unknown" : addr.getAddress().getHostAddress();
            return Mono.just("ip:" + ip);
        };
    }
}