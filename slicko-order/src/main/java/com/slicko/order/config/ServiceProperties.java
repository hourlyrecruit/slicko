package com.slicko.order.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.services")
public record ServiceProperties(
    Service auth,
    Service user,
    Service catalog,
    Service seller,
    Service inventory,
    Service payment
) {

    public record Service(String baseUrl) {
    }
}
