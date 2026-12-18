package com.example.library;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tiered fine (docs/specs/amende-progressive.md): 0.20 per day for the first 7 days late,
 * then 0.50 per day, capped at 10.00.
 */
class ProgressiveFineCalculatorTest {

    private static final BigDecimal RATE_020 = new BigDecimal("0.20");
    private static final BigDecimal RATE_050 = new BigDecimal("0.50");
    private static final BigDecimal CAP_10 = new BigDecimal("10.00");

    private final ProgressiveFineCalculator calculator = new ProgressiveFineCalculator();

    // ---- Criterion 1: boundaries of the default tiers (value and scale 2) ----

    @ParameterizedTest(name = "[{index}] {0} day(s) late -> {1}")
    @CsvSource({
            "0,                   0.00",
            "1,                   0.20",
            "3,                   0.60",
            "7,                   1.40",    // last day of the first tier
            "8,                   1.90",    // first day of the second tier
            "10,                  2.90",
            "24,                  9.90",    // last day under the cap
            "25,                  10.00",   // 10.40 capped
            "100,                 10.00",
            "9223372036854775807, 10.00"    // Long.MAX_VALUE: no overflow
    })
    void defaultTiersGiveTheExpectedAmount(long daysLate, String expected) {
        BigDecimal amount = calculator.compute(daysLate);

        assertEquals(new BigDecimal(expected), amount);   // BigDecimal.equals also checks the scale
        assertEquals(2, amount.scale());
    }

    @Test
    void longMaxValueRowReallyIsLongMaxValue() {
        assertEquals(new BigDecimal("10.00"), calculator.compute(Long.MAX_VALUE));
    }

    @Test
    void amountGrowsContinuouslyAcrossTheTierChange() {
        BigDecimal day7 = calculator.compute(7);
        BigDecimal day8 = calculator.compute(8);

        assertEquals(RATE_050, day8.subtract(day7));      // no jump to 4.00 (global-rate reading)
    }

    // ---- Criterion 2: negative days ----

    @ParameterizedTest(name = "[{index}] compute({0})")
    @ValueSource(longs = {-1, Long.MIN_VALUE})
    void negativeDaysLateThrow(long daysLate) {
        assertThrows(IllegalArgumentException.class, () -> calculator.compute(daysLate));
    }

    // ---- Criterion 3: default values ----

    @Test
    void noArgConstructorUsesTheDefaultValues() {
        assertAll(
                () -> assertEquals(new BigDecimal("0.20"), calculator.getInitialRate()),
                () -> assertEquals(7, calculator.getInitialDays()),
                () -> assertEquals(new BigDecimal("0.50"), calculator.getLaterRate()),
                () -> assertEquals(new BigDecimal("10.00"), calculator.getCap()));
    }

    @Test
    void defaultConstantsMatchTheSpecification() {
        assertAll(
                () -> assertEquals(new BigDecimal("0.20"), ProgressiveFineCalculator.DEFAULT_INITIAL_RATE),
                () -> assertEquals(7, ProgressiveFineCalculator.DEFAULT_INITIAL_DAYS),
                () -> assertEquals(new BigDecimal("0.50"), ProgressiveFineCalculator.DEFAULT_LATER_RATE),
                () -> assertEquals(new BigDecimal("10.00"), ProgressiveFineCalculator.DEFAULT_CAP));
    }

    @Test
    void isAFineCalculatorButNotAStandardOne() {
        assertInstanceOf(FineCalculator.class, calculator);
        assertFalse(StandardFineCalculator.class.isAssignableFrom(ProgressiveFineCalculator.class));
    }

    // ---- Criterion 4: constructor validation ----

    @ParameterizedTest(name = "[{index}] initialRate={0}, initialDays={1}, laterRate={2}, cap={3}")
    @CsvSource(value = {
            "NULL,  7,  0.50, 10.00",
            "-0.01, 7,  0.50, 10.00",
            "0.20,  -1, 0.50, 10.00",
            "0.20,  7,  NULL, 10.00",
            "0.20,  7,  -0.01, 10.00",
            "0.20,  7,  0.50, NULL",
            "0.20,  7,  0.50, -0.01"
    }, nullValues = "NULL")
    void invalidConstructorArgumentsThrow(BigDecimal initialRate, int initialDays,
                                          BigDecimal laterRate, BigDecimal cap) {
        assertThrows(IllegalArgumentException.class,
                () -> new ProgressiveFineCalculator(initialRate, initialDays, laterRate, cap));
    }

    @Test
    void minimumIntInitialDaysThrows() {
        assertThrows(IllegalArgumentException.class,
                () -> new ProgressiveFineCalculator(RATE_020, Integer.MIN_VALUE, RATE_050, CAP_10));
    }

    @Test
    void zeroRatesZeroDaysAndZeroCapAreAccepted() {
        ProgressiveFineCalculator zero = new ProgressiveFineCalculator(BigDecimal.ZERO, 0, BigDecimal.ZERO, BigDecimal.ZERO);

        assertEquals(new BigDecimal("0.00"), zero.getCap());
        assertEquals(new BigDecimal("0.00"), zero.compute(30));
    }

    // ---- Criterion 5: precision of the rates, rounding of the cap and of the result ----

    @Test
    void ratesKeepTheirPrecisionAndCapIsRounded() {
        ProgressiveFineCalculator precise = new ProgressiveFineCalculator(
                new BigDecimal("0.333"), 7, new BigDecimal("0.4567"), new BigDecimal("9.999"));

        assertAll(
                () -> assertEquals(new BigDecimal("0.333"), precise.getInitialRate()),
                () -> assertEquals(new BigDecimal("0.4567"), precise.getLaterRate()),
                () -> assertEquals(new BigDecimal("10.00"), precise.getCap()));
    }

    @Test
    void onlyTheResultIsRounded() {
        ProgressiveFineCalculator precise = new ProgressiveFineCalculator(
                new BigDecimal("0.333"), 7, RATE_050, CAP_10);

        assertEquals(new BigDecimal("1.00"), precise.compute(3));   // 0.999, not 3 x 0.33 = 0.99
    }

    @Test
    void roundedCapIsTheMaximumAmount() {
        ProgressiveFineCalculator capped = new ProgressiveFineCalculator(
                RATE_020, 7, RATE_050, new BigDecimal("9.999"));

        assertEquals(new BigDecimal("10.00"), capped.compute(25));   // 10.40 capped at 10.00
        assertEquals(new BigDecimal("9.90"), capped.compute(24));
    }

    @ParameterizedTest(name = "[{index}] rate {0} x 1 day -> {1}")
    @CsvSource({
            "0.125, 0.12",   // HALF_EVEN: tie goes to the even digit
            "0.135, 0.14",
            "0.126, 0.13"
    })
    void resultIsRoundedHalfEven(String rate, String expected) {
        ProgressiveFineCalculator c = new ProgressiveFineCalculator(new BigDecimal(rate), 7, RATE_050, CAP_10);

        assertEquals(new BigDecimal(expected), c.compute(1));
    }

    @Test
    void zeroCapGivesZero() {
        ProgressiveFineCalculator noFine = new ProgressiveFineCalculator(RATE_020, 7, RATE_050, BigDecimal.ZERO);

        assertEquals(new BigDecimal("0.00"), noFine.compute(10));
    }

    @Test
    void zeroRatesGiveZero() {
        ProgressiveFineCalculator free = new ProgressiveFineCalculator(BigDecimal.ZERO, 7, BigDecimal.ZERO, CAP_10);

        assertEquals(new BigDecimal("0.00"), free.compute(100));
    }

    // ---- Criterion 6: initialDays = 0 ----

    @ParameterizedTest(name = "[{index}] initialDays=0, {0} day(s) late -> {1}")
    @CsvSource({
            "0,  0.00",
            "1,  0.50",
            "3,  1.50",
            "20, 10.00",
            "30, 10.00"
    })
    void withoutAFirstTierEveryDayIsChargedAtTheLaterRate(long daysLate, String expected) {
        ProgressiveFineCalculator laterOnly = new ProgressiveFineCalculator(RATE_020, 0, RATE_050, CAP_10);

        assertEquals(0, laterOnly.getInitialDays());
        assertEquals(new BigDecimal(expected), laterOnly.compute(daysLate));
    }

    // ---- Decision: a decreasing scale is accepted ----

    @ParameterizedTest(name = "[{index}] decreasing scale, {0} day(s) late -> {1}")
    @CsvSource({
            "7,  3.50",     // 7 x 0.50
            "8,  3.70",     // 3.50 + 0.20
            "10, 4.10",     // 3.50 + 3 x 0.20
            "40, 10.00"     // 3.50 + 33 x 0.20 = 10.10 capped
    })
    void decreasingScaleIsAccepted(long daysLate, String expected) {
        ProgressiveFineCalculator decreasing = assertDoesNotThrow(
                () -> new ProgressiveFineCalculator(RATE_050, 7, RATE_020, CAP_10));

        assertEquals(new BigDecimal(expected), decreasing.compute(daysLate));
    }

    // ---- R7: stateless ----

    @Test
    void computeIsStateless() {
        BigDecimal first = calculator.compute(10);
        calculator.compute(100);

        assertEquals(first, calculator.compute(10));
        assertEquals(new BigDecimal("0.20"), calculator.getInitialRate());
    }

    @Test
    void largeInitialDaysKeepsEveryDayInTheFirstTier() {
        ProgressiveFineCalculator longFirstTier = new ProgressiveFineCalculator(
                RATE_020, Integer.MAX_VALUE, RATE_050, Money.MAX_VALUE);

        assertEquals(new BigDecimal("20.00"), longFirstTier.compute(100));
    }
}
