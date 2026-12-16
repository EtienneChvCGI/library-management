package com.example.library;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.params.provider.EnumSource.Mode.EXCLUDE;

class BookCopyTest {

    private Book book;
    private BookCopy copy;

    @BeforeEach
    void setUp() {
        book = new Book("978-0134685991", "Effective Java", 2018,
                new Author("A1", "Joshua Bloch", 1961), new Category("INFO", "Informatique"));
        copy = book.addCopy("C1");
    }

    @Test
    void newCopyIsAvailableAndBelongsToBook() {
        assertEquals("C1", copy.getCopyId());
        assertSame(book, copy.getBook());
        assertEquals(CopyStatus.AVAILABLE, copy.getStatus());
    }

    @ParameterizedTest(name = "[{index}] {0} --{1}--> {2}")
    @CsvSource({
            "AVAILABLE, markBorrowed, BORROWED",
            "BORROWED,  markReturned, AVAILABLE",
            "AVAILABLE, markReserved,       RESERVED",
            "RESERVED,  releaseReservation, AVAILABLE",
            "AVAILABLE, markLost,           LOST",
            "BORROWED,  markLost,           LOST",
            "RESERVED,  markLost,           LOST"
    })
    void allowedTransition(CopyStatus from, String action, CopyStatus expected) {
        bringTo(copy, from);

        apply(copy, action);

        assertEquals(expected, copy.getStatus());
    }

    @ParameterizedTest(name = "[{index}] {1} refused from {0}")
    @CsvSource({
            "BORROWED,  markBorrowed",
            "LOST,      markBorrowed",
            "AVAILABLE, markReturned",
            "LOST,      markReturned",
            "RESERVED,  markBorrowed",
            "RESERVED,  markReturned",
            "BORROWED,  markReserved",
            "RESERVED,  markReserved",
            "LOST,      markReserved",
            "AVAILABLE, releaseReservation",
            "BORROWED,  releaseReservation",
            "LOST,      releaseReservation",
            "LOST,      markLost"
    })
    void forbiddenTransitionThrowsAndKeepsStatus(CopyStatus from, String action) {
        bringTo(copy, from);

        assertThrows(IllegalStateException.class, () -> apply(copy, action));
        assertEquals(from, copy.getStatus());
    }

    @ParameterizedTest(name = "[{index}] markBorrowed refused from {0}")
    @EnumSource(value = CopyStatus.class, mode = EXCLUDE, names = "AVAILABLE")
    void markBorrowedIsRefusedUnlessAvailable(CopyStatus from) {
        bringTo(copy, from);

        assertThrows(IllegalStateException.class, copy::markBorrowed);
        assertEquals(from, copy.getStatus());
    }

    @ParameterizedTest(name = "[{index}] markReturned refused from {0}")
    @EnumSource(value = CopyStatus.class, mode = EXCLUDE, names = "BORROWED")
    void markReturnedIsRefusedUnlessBorrowed(CopyStatus from) {
        bringTo(copy, from);

        assertThrows(IllegalStateException.class, copy::markReturned);
        assertEquals(from, copy.getStatus());
    }

    @ParameterizedTest(name = "[{index}] markLost allowed from {0}")
    @EnumSource(value = CopyStatus.class, mode = EXCLUDE, names = "LOST")
    void markLostIsAllowedFromAnyStatusButLost(CopyStatus from) {
        bringTo(copy, from);

        copy.markLost();

        assertEquals(CopyStatus.LOST, copy.getStatus());
    }

    @Test
    void copyCanBeBorrowedAgainAfterReturn() {
        copy.markBorrowed();
        copy.markReturned();

        copy.markBorrowed();

        assertEquals(CopyStatus.BORROWED, copy.getStatus());
    }

    /** Puts a fresh (AVAILABLE) copy into the given status using the public transitions. */
    static void bringTo(BookCopy copy, CopyStatus status) {
        switch (status) {
            case AVAILABLE -> { }
            case BORROWED -> copy.markBorrowed();
            case LOST -> copy.markLost();
            case RESERVED -> copy.markReserved();
        }
        assertEquals(status, copy.getStatus());
    }

    private static void apply(BookCopy copy, String action) {
        switch (action) {
            case "markBorrowed" -> copy.markBorrowed();
            case "markReturned" -> copy.markReturned();
            case "markReserved" -> copy.markReserved();
            case "releaseReservation" -> copy.releaseReservation();
            case "markLost" -> copy.markLost();
            default -> throw new IllegalArgumentException("Unknown action " + action);
        }
    }
}
