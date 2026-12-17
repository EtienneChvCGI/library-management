package com.example.library;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class StandardFineCalculatorTest {

    private final FineCalculator calculator = new StandardFineCalculator();   // 0.20/day, cap 10.00

    // assertEquals on BigDecimal also checks the scale: "2.00" is not equal to "2.0".
    @ParameterizedTest(name = "[{index}] {0} days late -> {1}")
    @CsvSource({
            "0,   0.00",
            "1,   0.20",
            "3,   0.60",     // 3 x 0.20 is 0.6000000000000001 with doubles
            "10,  2.00",
            "49,  9.80",
            "50,  10.00",    // reaches the cap exactly
            "51,  10.00",
            "100, 10.00"     // 20.00 without the cap
    })
    void computeIsExactAndCapped(long daysLate, BigDecimal expected) {
        assertEquals(expected, calculator.compute(daysLate));
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @EnumSource(LateReturn.class)
    void computeMatchesEachLateReturnScenario(LateReturn scenario) {
        assertEquals(scenario.expectedFine, calculator.compute(scenario.daysLate));
    }

    @Test
    void negativeDaysLateThrows() {
        assertThrows(IllegalArgumentException.class, () -> calculator.compute(-1));
    }

    @Test
    void defaultsAreTwentyCentsPerDayCappedAtTen() {
        StandardFineCalculator standard = new StandardFineCalculator();

        assertEquals(new BigDecimal("0.20"), standard.getRatePerDay());
        assertEquals(new BigDecimal("10.00"), standard.getCap());
    }

    @ParameterizedTest(name = "[{index}] ratePerDay={0}, cap={1}, {2} days -> {3}")
    @CsvSource({
            "0.5,   20,  3,  1.50",
            "0.333, 100, 3,  1.00",   // 0.999 rounded HALF_EVEN to 2 decimals
            "1.00,  5,   10, 5.00"
    })
    void customRateAndCapAreRoundedToCents(BigDecimal rate, BigDecimal cap, long daysLate, BigDecimal expected) {
        assertEquals(expected, new StandardFineCalculator(rate, cap).compute(daysLate));
    }

    // An empty unquoted value is null.
    @ParameterizedTest(name = "[{index}] ratePerDay=<{0}>, cap=<{1}>")
    @CsvSource({
            "-0.20, 10.00",
            "0.20,  -1.00",
            ",      10.00",
            "0.20,  "
    })
    void invalidRateOrCapThrows(BigDecimal rate, BigDecimal cap) {
        assertThrows(IllegalArgumentException.class, () -> new StandardFineCalculator(rate, cap));
    }

    // ---- edge cases not covered above ----

    @Test
    void hugeNumberOfDaysIsCappedWithoutOverflow() {
        assertEquals(new BigDecimal("10.00"), calculator.compute(Long.MAX_VALUE));
    }

    @ParameterizedTest(name = "[{index}] rate {0}, cap {1}, {2} days -> {3}")
    @CsvSource({
            "0,    10.00, 100, 0.00",    // zero rate: never a fine
            "0.20, 0,     100, 0.00",    // zero cap: never a fine
            "0.20, 0.10,  1,   0.10",    // cap below the daily rate
            "0.20, 9.999, 100, 10.00"    // cap itself is rounded to cents
    })
    void zeroOrTinyRateAndCapBoundaries(BigDecimal rate, BigDecimal cap, long daysLate, BigDecimal expected) {
        assertEquals(expected, new StandardFineCalculator(rate, cap).compute(daysLate));
    }

    @Test
    void rateKeepsItsFullPrecisionButCapIsRounded() {
        StandardFineCalculator custom = new StandardFineCalculator(new BigDecimal("0.333"), new BigDecimal("9.999"));

        assertEquals(new BigDecimal("0.333"), custom.getRatePerDay());
        assertEquals(new BigDecimal("10.00"), custom.getCap());
    }
}
