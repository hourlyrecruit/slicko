package com.slicko.seller.enums;

/** Current state of a seller account (docs/slicko/02-SERVICE-DOCUMENTATION/seller-service.md s10.1). */
public enum SellerStatus {
    PENDING_APPROVAL,
    APPROVED,
    SUSPENDED,
    REJECTED,
    DEACTIVATED
}
