package com.example.library;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Bounds on the values accepted by {@link Money}. */
class MoneyTest {

    @ParameterizedTest(name = "[{index}] {0} is accepted as is")
    @ValueSource(strings = {
            "0", "0.00", "-0.00", "0.20", "10.00",
            "1000000.00",          // MAX_VALUE itself
            "1E+6",                // MAX_VALUE in scientific notation
            "0.0000000001",        // exactly MAX_DECIMALS decimals
            "0.20000000000000",    // trailing zeros don't count as decimals
            "1E-10"
    })
    void valuesWithinTheBoundsAreAccepted(String text) {
        BigDecimal value = new BigDecimal(text);

        assertSame(value, Money.requireNonNegativeExact(value, "Rate"));
    }

    @ParameterizedTest(name = "[{index}] {0} is rejected")
    @ValueSource(strings = {
            "1000000.01",          // just above MAX_VALUE
            "1E+7",
            "0.00000000001",       // MAX_DECIMALS + 1 decimals
            "1E-11",
            "0.33333333333333333333"
    })
    void valuesOutOfTheBoundsAreRejected(String text) {
        BigDecimal value = new BigDecimal(text);

        assertThrows(IllegalArgumentException.class, () -> Money.requireNonNegativeExact(value, "Rate"));
        assertThrows(IllegalArgumentException.class, () -> Money.requireNonNegative(value, "Cap"));
    }

    @ParameterizedTest(name = "[{index}] {0} is rejected quickly, with IllegalArgumentException")
    @ValueSource(strings = {
            "1E+100000000",        // would build a 10^8-digit number if rounded first
            "1E-999999999",
            "1E+2147483647",
            "1E-2147483647",
            "-1E+2147483647"
    })
    void extremeExponentsAreRejectedQuickly(String text) {
        BigDecimal value = new BigDecimal(text);

        assertTimeoutPreemptively(Duration.ofSeconds(1), () -> {
            assertThrows(IllegalArgumentException.class, () -> Money.requireNonNegative(value, "Cap"));
            assertThrows(IllegalArgumentException.class, () -> Money.requireNonNegativeExact(value, "Rate"));
        });
    }

    @Test
    void rejectedValueIsShortenedInTheMessage() {
        BigDecimal longValue = new BigDecimal("0." + "3".repeat(5_000));

        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> Money.requireNonNegativeExact(longValue, "Rate"));

        assertTrue(e.getMessage().length() < 120, e.getMessage());
        assertTrue(e.getMessage().startsWith("Rate must not have more than 10 decimals: 0.333"));
    }

    @Test
    void messagesStillNameTheValueAndTheBound() {
        IllegalArgumentException negative = assertThrows(IllegalArgumentException.class,
                () -> Money.requireNonNegative(new BigDecimal("-0.01"), "Cap"));
        IllegalArgumentException tooLarge = assertThrows(IllegalArgumentException.class,
                () -> Money.requireNonNegative(new BigDecimal("2000000"), "Cap"));

        assertEquals("Cap must not be negative: -0.01", negative.getMessage());
        assertEquals("Cap must not exceed 1000000.00: 2000000", tooLarge.getMessage());
    }

    @Test
    void calculatorsAndFinesUseTheBounds() {
        BigDecimal tooLarge = new BigDecimal("1E+100000000");
        BigDecimal tooPrecise = new BigDecimal("1E-11");

        assertThrows(IllegalArgumentException.class,
                () -> new StandardFineCalculator(new BigDecimal("0.20"), tooLarge));
        assertThrows(IllegalArgumentException.class,
                () -> new StandardFineCalculator(tooPrecise, new BigDecimal("10.00")));
        assertThrows(IllegalArgumentException.class,
                () -> new ProgressiveFineCalculator(new BigDecimal("0.20"), 7, tooPrecise, new BigDecimal("10.00")));
        assertThrows(IllegalArgumentException.class,
                () -> new ProgressiveFineCalculator(new BigDecimal("0.20"), 7, new BigDecimal("0.50"), tooLarge));
        assertThrows(IllegalArgumentException.class, () -> new Fine("F1", tooLarge));
    }
}
