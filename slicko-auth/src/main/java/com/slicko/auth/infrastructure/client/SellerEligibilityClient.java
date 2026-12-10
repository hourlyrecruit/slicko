package com.slicko.auth.infrastructure.client;

import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

@Component
public class SellerEligibilityClient {
    private final RestTemplate restTemplate;
    private final String baseUrl;

    public SellerEligibilityClient(@Value("${seller.service.url:http://localhost:8083}") String baseUrl) {
        this.restTemplate = new RestTemplate();
        this.baseUrl = baseUrl;
    }

    public String resolveSellerStatus(UUID userId) {
        try {
            ResponseEntity<String> res = restTemplate.getForEntity(baseUrl + "/internal/v1/sellers/by-user/" + userId + "/eligibility", String.class);
            if (res.getStatusCode().is2xxSuccessful() && res.getBody() != null) {
                // expect JSON with status field; naive parse
                String body = res.getBody();
                if (body.contains("APPROVED")) return "APPROVED";
                if (body.contains("SUSPENDED")) return "SUSPENDED";
                if (body.contains("REJECTED")) return "REJECTED";
            }
        } catch (Exception ignored) {}
        return null;
    }
}