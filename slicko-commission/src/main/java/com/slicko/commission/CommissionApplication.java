package com.slicko.commission;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Commission Management Service.
 *
 * Owns commission rules, the per-seller-order commission record, the seller earnings ledger and
 * manual settlement batches. Commission is calculated once per seller order and reversed on refund.
 * Port 8089, database commission_db (owned ONLY by this service).
 *
 * Reference: docs/slicko/02-SERVICE-DOCUMENTATION/commission-service.md
 */
@SpringBootApplication(scanBasePackages = {"com.slicko.commission"})
public class CommissionApplication {
    public static void main(String[] args) { SpringApplication.run(CommissionApplication.class, args); }
}
