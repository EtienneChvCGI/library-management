package com.example.library;

import java.math.BigDecimal;

/**
 * A tiered fine: {@code initialRate} per day for the first {@code initialDays} days late,
 * then {@code laterRate} for each following day, the total being capped.
 *
 * <p>With the default values, 7 days late cost 1.40, 8 days cost 1.90, and the cap of
 * 10.00 is reached at 25 days. The calculator is stateless. Only the final amount is
 * rounded (2 decimals, {@code HALF_EVEN}); the rates keep their full precision.
 */
public final class ProgressiveFineCalculator implements FineCalculator {

    /** Default rate per day for the first tier: 0.20. */
    public static final BigDecimal DEFAULT_INITIAL_RATE = new BigDecimal("0.20");
    /** Default number of days charged at the initial rate: 7. */
    public static final int DEFAULT_INITIAL_DAYS = 7;
    /** Default rate per day once the first tier is over: 0.50. */
    public static final BigDecimal DEFAULT_LATER_RATE = new BigDecimal("0.50");
    /** Default maximum amount of a fine: 10.00. */
    public static final BigDecimal DEFAULT_CAP = new BigDecimal("10.00");

    private final BigDecimal initialRate;
    private final int initialDays;
    private final BigDecimal laterRate;
    private final BigDecimal cap;

    /** 0.20 per day for the first 7 days late, then 0.50 per day, capped at 10.00. */
    public ProgressiveFineCalculator() {
        this(DEFAULT_INITIAL_RATE, DEFAULT_INITIAL_DAYS, DEFAULT_LATER_RATE, DEFAULT_CAP);
    }

    /**
     * Creates a tiered calculator. The rates keep their precision; the cap is rounded to
     * 2 decimals. No consistency between the two rates is required.
     *
     * @param initialRate rate per day for the first {@code initialDays} days, not negative
     * @param initialDays number of days charged at {@code initialRate}, not negative
     *                    ({@code 0} charges every day at {@code laterRate})
     * @param laterRate   rate per day after the first tier, not negative
     * @param cap         maximum amount, not negative
     * @throws IllegalArgumentException if a rate or the cap is null or negative,
     *                                  or if {@code initialDays} is negative
     */
    public ProgressiveFineCalculator(BigDecimal initialRate, int initialDays,
                                     BigDecimal laterRate, BigDecimal cap) {
        // Only the final amount is rounded, so the rates keep their precision.
        this.initialRate = Money.requireNonNegativeExact(initialRate, "Initial rate");
        if (initialDays < 0) {
            throw new IllegalArgumentException("Initial days must not be negative: " + initialDays);
        }
        this.initialDays = initialDays;
        this.laterRate = Money.requireNonNegativeExact(laterRate, "Later rate");
        this.cap = Money.requireNonNegative(cap, "Cap");
    }

    /** @return the rate per day for the first tier, with its full precision */
    public BigDecimal getInitialRate() {
        return initialRate;
    }

    /** @return the number of days charged at the initial rate */
    public int getInitialDays() {
        return initialDays;
    }

    /** @return the rate per day after the first tier, with its full precision */
    public BigDecimal getLaterRate() {
        return laterRate;
    }

    /** @return the maximum amount of a fine, with 2 decimals */
    public BigDecimal getCap() {
        return cap;
    }

    /**
     * Computes {@code min(cap, initialRate x min(d, initialDays) + laterRate x max(0, d - initialDays))},
     * rounded to 2 decimals. Arithmetic is done in {@link BigDecimal}, so even
     * {@link Long#MAX_VALUE} days cannot overflow.
     *
     * @param daysLate number of days late, not negative
     * @return the fine amount with 2 decimals
     * @throws IllegalArgumentException if {@code daysLate} is negative
     */
    @Override
    public BigDecimal compute(long daysLate) {
        if (daysLate < 0) {
            throw new IllegalArgumentException("Days late must not be negative: " + daysLate);
        }
        // daysLate >= 0 and initialDays >= 0, so neither min nor the subtraction can overflow.
        long initialTierDays = Math.min(daysLate, initialDays);
        long laterTierDays = daysLate - initialTierDays;
        BigDecimal amount = initialRate.multiply(BigDecimal.valueOf(initialTierDays))
                .add(laterRate.multiply(BigDecimal.valueOf(laterTierDays)));
        return amount.min(cap).setScale(Money.SCALE, Money.ROUNDING);
    }
}
