package com.slicko.shipping.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {
    @Bean
    OpenAPI shippingOpenApi() {
        return new OpenAPI().info(new Info().title("SLICKO Shipping & Delivery Service").version("v1"));
    }
}
