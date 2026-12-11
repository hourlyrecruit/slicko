package com.slicko.catalog.util;

import com.slicko.catalog.client.SellerEligibilityResponse;
import com.slicko.catalog.client.SellerServiceClient;
import com.slicko.catalog.exception.BadRequestException;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

@Component
public class CurrentSellerResolver {

    private final SellerServiceClient sellerClient;

    public CurrentSellerResolver(SellerServiceClient sellerClient) {
        this.sellerClient = sellerClient;
    }

    public UUID resolve() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || auth.getName() == null) {
            throw new BadRequestException("Authentication required");
        }
        UUID userId;
        try {
            userId = UUID.fromString(auth.getName());
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("Invalid user id in token");
        }
        var envelope = sellerClient.checkSellerEligibilityByUser(userId);
        SellerEligibilityResponse resp = envelope == null ? null : envelope.data();
        if (resp == null || !resp.eligible() || resp.sellerId() == null) {
            throw new BadRequestException("Seller is not eligible");
        }
        return resp.sellerId();
    }
}
