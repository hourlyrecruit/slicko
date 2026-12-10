
package com.slicko.inventory.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.servers.Server;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI inventoryOpenAPI() {

        return new OpenAPI()
            .info(new Info()
                .title("SLICKO Inventory Service API")
                .description(
                    "REST API documentation for SLICKO Inventory Service. " +
                        "Provides stock management, stock adjustments, " +
                        "inventory availability, reservations and stock movements."
                )
                .version("v1.0.0")
                .contact(new Contact()
                    .name("SLICKO Development Team")
                    .email("support@slicko.com"))
                .license(new License()
                    .name("Proprietary")
                    .url("https://slicko.com")))
            .servers(List.of(
                new Server()
                    .url("http://localhost:8085")
                    .description("Local Development Server")
            ))
            .components(new Components());
    }
}
