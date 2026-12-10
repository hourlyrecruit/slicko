
package com.slicko.catalog.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI catalogOpenApi() {

        Contact contact = new Contact()
            .name("SLICKO Development Team")
            .email("support@slicko.com");

        License license = new License()
            .name("Proprietary")
            .url("https://slicko.com");

        Info info = new Info()
            .title("SLICKO Catalog Service API")
            .version("v1")
            .description("""
                        SLICKO Product Catalog Service API.

                        Provides APIs for:
                        - Product catalog and product browsing
                        - Category management
                        - Brand management
                        - Product variants and SKU management
                        - Product images and attributes
                        - Product moderation and approval
                        - Internal checkout product validation
                        """)
            .contact(contact)
            .license(license);

        return new OpenAPI()
            .info(info);
    }
}
