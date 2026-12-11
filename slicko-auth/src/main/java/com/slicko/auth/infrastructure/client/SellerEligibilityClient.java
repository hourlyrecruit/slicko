package com.slicko.auth.infrastructure.client;

import com.slicko.auth.security.JwtService;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

@Component
public class SellerEligibilityClient {
    private static final UUID SERVICE_SUBJECT =
        UUID.nameUUIDFromBytes("auth-service".getBytes());

    private final RestTemplate restTemplate;
    private final String baseUrl;
    private final JwtService jwtService;
    private final String callerService;
    private final String internalToken;

    public SellerEligibilityClient(
            @Value("${seller.service.url:http://localhost:8083}") String baseUrl,
            JwtService jwtService,
            @Value("${spring.application.name:slicko-auth}") String callerService,
            @Value("${INTERNAL_SERVICE_TOKEN:}") String internalToken) {
        this.restTemplate = new RestTemplate();
        this.baseUrl = baseUrl;
        this.jwtService = jwtService;
        this.callerService = callerService;
        this.internalToken = internalToken == null ? "" : internalToken;
    }

    public String resolveSellerStatus(UUID userId) {
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.set("X-Caller-Service", callerService);
            if (!internalToken.isBlank()) {
                headers.set("X-Internal-Service-Token", internalToken);
            }
            // The seller internal endpoint also needs a bearer token; mint a short service token.
            headers.setBearerAuth(jwtService.issueAccessToken(
                SERVICE_SUBJECT, List.of("SYSTEM"), List.of(), 60));
            ResponseEntity<String> res = restTemplate.exchange(
                baseUrl + "/internal/v1/sellers/by-user/" + userId + "/eligibility",
                HttpMethod.GET,
                new HttpEntity<>(headers),
                String.class);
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