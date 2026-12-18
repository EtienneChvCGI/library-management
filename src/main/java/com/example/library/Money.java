package com.example.library;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Money helpers. Amounts are {@link BigDecimal}s with exactly 2 decimals, never doubles,
 * so that 10 x 0.20 is exactly 2.00.
 *
 * <p>Validated values are bounded ({@link #MAX_VALUE}, {@link #MAX_DECIMALS}) before any
 * rounding or arithmetic, so that an absurd value such as {@code 1E+100000000} is rejected
 * with an {@link IllegalArgumentException} instead of exhausting memory or throwing an
 * {@link ArithmeticException}.
 */
final class Money {

    static final int SCALE = 2;
    static final RoundingMode ROUNDING = RoundingMode.HALF_EVEN;
    static final BigDecimal ZERO = BigDecimal.ZERO.setScale(SCALE, ROUNDING);

    /** Largest amount or rate accepted: 1 000 000.00. */
    static final BigDecimal MAX_VALUE = new BigDecimal("1000000.00");

    /** Largest number of significant decimals accepted (trailing zeros don't count). */
    static final int MAX_DECIMALS = 10;

    /** Longest rendering of a rejected value quoted in an exception message. */
    private static final int MAX_QUOTED_LENGTH = 30;

    private Money() {
    }

    /** Returns the amount with 2 decimals; rejects null, negative and out-of-bounds amounts. */
    static BigDecimal requireNonNegative(BigDecimal amount, String what) {
        return requireNonNegativeExact(amount, what).setScale(SCALE, ROUNDING);
    }

    /**
     * Rejects null, negative and out-of-bounds values but keeps the full precision, for values
     * such as a rate that are multiplied before the result is rounded (rounding them first
     * would add an error).
     *
     * @throws IllegalArgumentException if the value is null, negative, above {@link #MAX_VALUE}
     *                                  or has more than {@link #MAX_DECIMALS} significant decimals
     */
    static BigDecimal requireNonNegativeExact(BigDecimal value, String what) {
        Validation.requireNonNull(value, what);
        if (value.signum() < 0) {
            throw new IllegalArgumentException(what + " must not be negative: " + quote(value));
        }
        // compareTo and stripTrailingZeros stay cheap even for extreme exponents.
        if (value.compareTo(MAX_VALUE) > 0) {
            throw new IllegalArgumentException(what + " must not exceed " + MAX_VALUE + ": " + quote(value));
        }
        if (value.signum() > 0 && value.stripTrailingZeros().scale() > MAX_DECIMALS) {
            throw new IllegalArgumentException(
                    what + " must not have more than " + MAX_DECIMALS + " decimals: " + quote(value));
        }
        return value;
    }

    /** The value as text, shortened so that a huge value cannot flood a message or a log. */
    private static String quote(BigDecimal value) {
        String text = value.toString();   // scientific notation for extreme exponents, so short
        return text.length() <= MAX_QUOTED_LENGTH ? text : text.substring(0, MAX_QUOTED_LENGTH) + "...";
    }
}
