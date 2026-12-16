package com.example.library;

import java.math.BigDecimal;

public interface FineCalculator {

    /**
     * Returns the fine for a loan returned {@code daysLate} days after its due date,
     * with 2 decimals. Zero means no fine.
     *
     * @throws IllegalArgumentException if {@code daysLate} is negative
     */
    BigDecimal compute(long daysLate);
}
