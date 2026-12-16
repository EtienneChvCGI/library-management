package com.example.library;

import java.math.BigDecimal;

/** Late-return scenarios for the standard calculator (0.20 per day, capped at 10.00). */
enum LateReturn {

    ON_TIME(0, "0.00"),
    ONE_DAY(1, "0.20"),
    TEN_DAYS(10, "2.00"),
    HUNDRED_DAYS(100, "10.00");   // 100 x 0.20 = 20.00, capped

    final int daysLate;
    final BigDecimal expectedFine;

    LateReturn(int daysLate, String expectedFine) {
        this.daysLate = daysLate;
        this.expectedFine = new BigDecimal(expectedFine);
    }
}
