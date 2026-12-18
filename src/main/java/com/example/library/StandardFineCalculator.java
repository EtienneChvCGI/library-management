package com.example.library;

import java.math.BigDecimal;

/** A fixed amount per day late, capped. */
public final class StandardFineCalculator implements FineCalculator {

    public static final BigDecimal DEFAULT_RATE_PER_DAY = new BigDecimal("0.20");
    public static final BigDecimal DEFAULT_CAP = new BigDecimal("10.00");

    private final BigDecimal ratePerDay;
    private final BigDecimal cap;

    /** 0.20 per day late, capped at 10.00. */
    public StandardFineCalculator() {
        this(DEFAULT_RATE_PER_DAY, DEFAULT_CAP);
    }

    public StandardFineCalculator(BigDecimal ratePerDay, BigDecimal cap) {
        // Only the final amount is rounded, so the rate keeps its precision.
        this.ratePerDay = Money.requireNonNegativeExact(ratePerDay, "Rate per day");
        this.cap = Money.requireNonNegative(cap, "Cap");
    }

    public BigDecimal getRatePerDay() {
        return ratePerDay;
    }

    public BigDecimal getCap() {
        return cap;
    }

    @Override
    public BigDecimal compute(long daysLate) {
        if (daysLate < 0) {
            throw new IllegalArgumentException("Days late must not be negative: " + daysLate);
        }
        BigDecimal amount = ratePerDay.multiply(BigDecimal.valueOf(daysLate));
        return amount.min(cap).setScale(Money.SCALE, Money.ROUNDING);
    }
}
