package com.slicko.common.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.slicko.common.error.CorrelationIdFilter;
import com.slicko.common.error.GlobalExceptionHandler;
import com.slicko.common.security.InternalServiceAuthenticationFilter;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

@AutoConfiguration
public class SlickoCommonAutoConfiguration {
    @Bean CorrelationIdFilter correlationIdFilter() { return new CorrelationIdFilter(); }
    @Bean GlobalExceptionHandler globalExceptionHandler() { return new GlobalExceptionHandler(); }

    /**
     * Shared service-token check for /internal/**; fail-closed when the token
     * is unset or short. Each service adds this filter to its security chain
     * after JWT validation. The FilterRegistrationBean is disabled so it does
     * not also run as a plain servlet filter before the security chain.
     */
    @Bean
    InternalServiceAuthenticationFilter internalServiceAuthenticationFilter(
            @Value("${INTERNAL_SERVICE_TOKEN:}") String internalToken,
            @Value("${slicko.internal.allowed-callers:slicko-order,slicko-payment,slicko-auth,slicko-catalog,slicko-inventory,slicko-cart,slicko-commission,slicko-shipping,slicko-seller,slicko-gateway}") String allowedCallersCsv,
            ObjectMapper objectMapper) {
        return new InternalServiceAuthenticationFilter(internalToken, allowedCallersCsv, objectMapper);
    }

    @Bean
    org.springframework.boot.web.servlet.FilterRegistrationBean<InternalServiceAuthenticationFilter>
    internalServiceAuthenticationFilterRegistration(InternalServiceAuthenticationFilter filter) {
        var registration = new org.springframework.boot.web.servlet.FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }

    /** Feign: forward the user's JWT and correlation id on user-context calls (PDF s22.2). */
    @Configuration
    @ConditionalOnClass(name = "feign.RequestInterceptor")
    static class FeignForwarding {
        @Bean feign.RequestInterceptor slickoFeignInterceptor(
                @Value("${spring.application.name:}") String serviceName,
                @Value("${INTERNAL_SERVICE_TOKEN:}") String internalToken) {
            return template -> {
                var attrs = RequestContextHolder.getRequestAttributes();
                if (attrs instanceof ServletRequestAttributes sra) {
                    String auth = sra.getRequest().getHeader("Authorization");
                    if (auth != null) template.header("Authorization", auth);
                }
                String cid = org.slf4j.MDC.get(CorrelationIdFilter.MDC_KEY);
                if (cid != null) template.header(CorrelationIdFilter.HEADER, cid);
                // Service-to-service proof for /internal/** calls. The caller
                // header alone is never trusted by the receiver.
                if (serviceName != null && !serviceName.isBlank()) {
                    template.header("X-Caller-Service", serviceName);
                }
                if (internalToken != null && !internalToken.isBlank()) {
                    template.header("X-Internal-Service-Token", internalToken);
                }
            };
        }
    }
}
