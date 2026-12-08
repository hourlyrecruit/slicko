package com.slicko.gateway;

import java.util.List;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cloud.gateway.config.GatewayProperties;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class RouteMappingIntegrationTests {

    @Autowired
    GatewayProperties gatewayProperties;

    @Test
    void documentedRoutesRegistered() {
        List<String> ids = gatewayProperties.getRoutes().stream().map(r -> r.getId()).toList();
        Assertions.assertTrue(ids.contains("catalog-public"), "missing catalog-public: " + ids);
        Assertions.assertTrue(ids.contains("users"), "missing users: " + ids);
        Assertions.assertTrue(ids.contains("orders"), "missing orders: " + ids);
        Assertions.assertTrue(ids.contains("auth"), "missing auth: " + ids);
        Assertions.assertTrue(ids.contains("shipping-tracking"), "missing shipping-tracking: " + ids);
    }
}