package com.slicko.catalog.config;

import feign.codec.ErrorDecoder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Logs the real downstream status when a catalog Feign call fails, instead of
 * swallowing it. Callers such as checkout validation still treat a failure as
 * "not eligible", but the cause is visible in the log.
 */
@Configuration
public class FeignLoggingConfig {

    private static final Logger log = LoggerFactory.getLogger(FeignLoggingConfig.class);

    @Bean
    ErrorDecoder loggingErrorDecoder() {
        ErrorDecoder delegate = new ErrorDecoder.Default();
        return (methodKey, response) -> {
            log.warn("Seller eligibility call failed: {} -> HTTP {}", methodKey, response.status());
            return delegate.decode(methodKey, response);
        };
    }

    // Caller, token and correlation headers come from the shared Feign
    // interceptor in slicko-common (SlickoCommonAutoConfiguration).
}
