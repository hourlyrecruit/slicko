package com.slicko.seller;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Seller Management Service.
 *
 * Owns seller identity (business profile), applications, documents, approval status and the
 * eligibility contract other services call before allowing a seller to act.
 * Port 8083, database seller_db (owned ONLY by this service).
 *
 * Reference: docs/slicko/02-SERVICE-DOCUMENTATION/seller-service.md
 */
@SpringBootApplication(scanBasePackages = {"com.slicko.seller"})
@EnableScheduling
public class SellerApplication {
    public static void main(String[] args) { SpringApplication.run(SellerApplication.class, args); }
}
