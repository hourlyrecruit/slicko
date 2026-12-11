package com.slicko.shipping.config;

import java.time.Duration;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * REST clients for the Order and Seller services (timeouts 2-3 s internal). The caller's JWT and the correlation id are
 * forwarded; X-Caller-Service identifies this service for the internal allowlist.
 */
@Configuration
public class ClientsConfig {
    private final String callerService;
    private final String internalToken;

    public ClientsConfig(
            @Value("${spring.application.name:shipping-service}") String callerService,
            @Value("${INTERNAL_SERVICE_TOKEN:}") String internalToken) {
        this.callerService = callerService;
        this.internalToken = internalToken == null ? "" : internalToken;
    }

    private ClientHttpRequestInterceptor forwarding() {
        return (request, body, execution) -> {
            if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes sra) {
                String auth = sra.getRequest().getHeader("Authorization");
                if (auth != null) request.getHeaders().set("Authorization", auth);
            }
            String cid = MDC.get("correlationId");
            if (cid != null) request.getHeaders().set("X-Correlation-Id", cid);
            request.getHeaders().set("X-Caller-Service", callerService);
            if (!internalToken.isBlank()) {
                request.getHeaders().set("X-Internal-Service-Token", internalToken);
            }
            return execution.execute(request, body);
        };
    }

    private RestClient build(String baseUrl, long timeoutMs) {
        SimpleClientHttpRequestFactory f = new SimpleClientHttpRequestFactory();
        f.setConnectTimeout(Duration.ofMillis(timeoutMs));
        f.setReadTimeout(Duration.ofMillis(timeoutMs));
        return RestClient.builder().baseUrl(baseUrl).requestFactory(f).requestInterceptor(forwarding()).build();
    }

    @Bean
    RestClient orderRestClient(@Value("${slicko.services.order-url:http://localhost:8087}") String url,
                               @Value("${slicko.services.timeout-ms:3000}") long timeoutMs) { return build(url, timeoutMs); }

    @Bean
    RestClient sellerRestClient(@Value("${slicko.services.seller-url:http://localhost:8083}") String url,
                                @Value("${slicko.services.timeout-ms:3000}") long timeoutMs) { return build(url, timeoutMs); }
}
