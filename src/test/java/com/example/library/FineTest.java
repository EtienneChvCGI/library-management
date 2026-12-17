package com.example.library;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class FineTest {

    @Test
    void newFineIsUnpaid() {
        Fine fine = new Fine("F1", new BigDecimal("2.00"));

        assertEquals("F1", fine.getId());
        assertEquals(new BigDecimal("2.00"), fine.getAmount());
        assertFalse(fine.isPaid());
    }

    @ParameterizedTest(name = "[{index}] {0} -> {1}")
    @CsvSource({
            "2,     2.00",
            "0.2,   0.20",
            "1.005, 1.00",   // HALF_EVEN: ...0.005 goes to the even cent
            "1.015, 1.02"
    })
    void amountIsStoredWithTwoDecimals(BigDecimal given, BigDecimal stored) {
        assertEquals(stored, new Fine("F1", given).getAmount());
    }

    @Test
    void payMarksFineAsPaid() {
        Fine fine = new Fine("F1", new BigDecimal("2.00"));

        fine.pay();

        assertTrue(fine.isPaid());
    }

    @Test
    void payTwiceThrows() {
        Fine fine = new Fine("F1", new BigDecimal("2.00"));
        fine.pay();

        assertThrows(IllegalStateException.class, fine::pay);
        assertTrue(fine.isPaid());
    }

    @ParameterizedTest(name = "[{index}] id=<{0}>, amount=<{1}>")
    @CsvSource({
            "F1,  -0.20",
            "F1,  ",
            "'',  2.00",
            ",    2.00"
    })
    void invalidFineThrows(String id, BigDecimal amount) {
        assertThrows(IllegalArgumentException.class, () -> new Fine(id, amount));
    }

    @Test
    void zeroAmountIsAcceptedWithTwoDecimals() {
        Fine fine = new Fine("F0", BigDecimal.ZERO);

        assertEquals(new BigDecimal("0.00"), fine.getAmount());
        assertFalse(fine.isPaid());
    }

    @Test
    void blankIdThrows() {
        assertThrows(IllegalArgumentException.class, () -> new Fine("   ", new BigDecimal("1.00")));
    }
}
