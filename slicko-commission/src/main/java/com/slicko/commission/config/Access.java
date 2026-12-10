package com.slicko.commission.config;

/**
 * Authorisation expressions. The role fallback exists because slicko-auth does not seed
 * commission.manage or settlement.manage yet; remove it once it does.
 */
public final class Access {

    private Access() { }

    public static final String COMMISSION_MANAGE =
        "hasAnyRole('ADMIN','SUPER_ADMIN') or hasAuthority('commission.manage')";
    public static final String COMMISSION_READ =
        "hasAnyRole('ADMIN','SUPER_ADMIN','SUPPORT') or hasAuthority('commission.manage')";
    public static final String SETTLEMENT_MANAGE =
        "hasAnyRole('ADMIN','SUPER_ADMIN') or hasAuthority('settlement.manage')";
    public static final String SELLER = "hasRole('SELLER')";
}
