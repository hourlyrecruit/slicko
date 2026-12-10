package com.slicko.commission.service;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Integer-paise arithmetic, rounding HALF_UP. */
public final class MoneyMath {

    private MoneyMath() { }

    /** amount x rateBps / 10000. */
    public static long basisPoints(long amountPaise, int rateBps) {
        return proportion(amountPaise, rateBps, 10_000);
    }

    /** value x part / whole. BigDecimal avoids overflow of the intermediate product. */
    public static long proportion(long value, long part, long whole) {
        if (whole <= 0) throw new IllegalArgumentException("whole must be positive");
        return BigDecimal.valueOf(value).multiply(BigDecimal.valueOf(part))
            .divide(BigDecimal.valueOf(whole), 0, RoundingMode.HALF_UP)
            .longValueExact();
    }
}
