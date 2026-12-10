package com.slicko.seller.service;

import com.slicko.seller.enums.SellerStatus;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/** The only allowed seller status transitions (seller-service.md s10.1). */
public final class SellerStatusPolicy {

    private static final Map<SellerStatus, Set<SellerStatus>> ALLOWED = new EnumMap<>(SellerStatus.class);

    static {
        ALLOWED.put(SellerStatus.PENDING_APPROVAL, EnumSet.of(SellerStatus.APPROVED, SellerStatus.REJECTED));
        ALLOWED.put(SellerStatus.REJECTED, EnumSet.of(SellerStatus.PENDING_APPROVAL));
        ALLOWED.put(SellerStatus.APPROVED, EnumSet.of(SellerStatus.SUSPENDED, SellerStatus.DEACTIVATED));
        ALLOWED.put(SellerStatus.SUSPENDED, EnumSet.of(SellerStatus.APPROVED, SellerStatus.DEACTIVATED));
        ALLOWED.put(SellerStatus.DEACTIVATED, EnumSet.noneOf(SellerStatus.class));
    }

    private SellerStatusPolicy() { }

    public static boolean canTransition(SellerStatus from, SellerStatus to) {
        return ALLOWED.getOrDefault(from, Set.of()).contains(to);
    }

    /** Only an APPROVED seller may sell. */
    public static boolean isEligible(SellerStatus status) {
        return status == SellerStatus.APPROVED;
    }
}
