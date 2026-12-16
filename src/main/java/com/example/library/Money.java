package com.example.library;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Money helpers. Amounts are {@link BigDecimal}s with exactly 2 decimals, never doubles,
 * so that 10 x 0.20 is exactly 2.00.
 */
final class Money {

    static final int SCALE = 2;
    static final RoundingMode ROUNDING = RoundingMode.HALF_EVEN;
    static final BigDecimal ZERO = BigDecimal.ZERO.setScale(SCALE, ROUNDING);

    private Money() {
    }

    /** Returns the amount with 2 decimals; rejects null and negative amounts. */
    static BigDecimal requireNonNegative(BigDecimal amount, String what) {
        return requireNonNegativeExact(amount, what).setScale(SCALE, ROUNDING);
    }

    /**
     * Rejects null and negative values but keeps the full precision, for values such as a
     * rate that are multiplied before the result is rounded (rounding them first would
     * add an error).
     */
    static BigDecimal requireNonNegativeExact(BigDecimal value, String what) {
        Validation.requireNonNull(value, what);
        if (value.signum() < 0) {
            throw new IllegalArgumentException(what + " must not be negative: " + value);
        }
        return value;
    }
}
