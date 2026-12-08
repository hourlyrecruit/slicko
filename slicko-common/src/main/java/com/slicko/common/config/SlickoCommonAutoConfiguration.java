package com.slicko.common.config;

import com.slicko.common.error.CorrelationIdFilter;
import com.slicko.common.error.GlobalExceptionHandler;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

@AutoConfiguration
public class SlickoCommonAutoConfiguration {
    @Bean CorrelationIdFilter correlationIdFilter() { return new CorrelationIdFilter(); }
    @Bean GlobalExceptionHandler globalExceptionHandler() { return new GlobalExceptionHandler(); }

    /** Feign: forward the user's JWT and correlation id on user-context calls (PDF s22.2). */
    @Configuration
    @ConditionalOnClass(name = "feign.RequestInterceptor")
    static class FeignForwarding {
        @Bean feign.RequestInterceptor slickoFeignInterceptor() {
            return template -> {
                var attrs = RequestContextHolder.getRequestAttributes();
                if (attrs instanceof ServletRequestAttributes sra) {
                    String auth = sra.getRequest().getHeader("Authorization");
                    if (auth != null) template.header("Authorization", auth);
                }
                String cid = org.slf4j.MDC.get(CorrelationIdFilter.MDC_KEY);
                if (cid != null) template.header(CorrelationIdFilter.HEADER, cid);
            };
        }
    }
}
