package com.example.library;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.params.provider.EnumSource.Mode.EXCLUDE;

class ReservationTest {

    private static final LocalDate CREATED_AT = LocalDate.of(2026, 1, 5);

    private RecordingNotifier notifier;
    private Member alice;
    private Book book;
    private BookCopy copy;
    private Reservation reservation;

    @BeforeEach
    void setUp() {
        notifier = new RecordingNotifier();
        alice = new RegularMember("M1", "Alice", "alice@example.com");
        book = TestBooks.book("978-0134685991", "Effective Java", "Joshua Bloch", 2018);
        copy = book.getCopies().get(0);
        reservation = new Reservation("R1", alice, book, CREATED_AT, notifier);
    }

    // ---- creation ----

    @Test
    void newReservationIsActiveAndNotFulfilled() {
        assertEquals("R1", reservation.getId());
        assertSame(alice, reservation.getMember());
        assertSame(book, reservation.getBook());
        assertEquals(CREATED_AT, reservation.getCreatedAt());
        assertTrue(reservation.isActive());
        assertFalse(reservation.isFulfilled());
        assertTrue(reservation.getFulfilledBy().isEmpty());
        assertTrue(notifier.sent.isEmpty());
    }

    @Test
    void invalidArgumentsThrow() {
        assertThrows(IllegalArgumentException.class, () -> new Reservation(" ", alice, book, CREATED_AT, notifier));
        assertThrows(IllegalArgumentException.class, () -> new Reservation("R2", null, book, CREATED_AT, notifier));
        assertThrows(IllegalArgumentException.class, () -> new Reservation("R2", alice, null, CREATED_AT, notifier));
        assertThrows(IllegalArgumentException.class, () -> new Reservation("R2", alice, book, null, notifier));
        assertThrows(IllegalArgumentException.class, () -> new Reservation("R2", alice, book, CREATED_AT, null));
    }

    // ---- cancel ----

    @Test
    void cancelDeactivatesReservationWithoutNotification() {
        reservation.cancel();

        assertFalse(reservation.isActive());
        assertFalse(reservation.isFulfilled());
        assertEquals(CopyStatus.AVAILABLE, copy.getStatus());
        assertTrue(notifier.sent.isEmpty());
    }

    @Test
    void cancelTwiceThrows() {
        reservation.cancel();

        assertThrows(IllegalStateException.class, reservation::cancel);
    }

    @Test
    void cancelFulfilledReservationThrows() {
        reservation.fulfill(copy);

        assertThrows(IllegalStateException.class, reservation::cancel);
        assertEquals(CopyStatus.RESERVED, copy.getStatus());
    }

    // ---- fulfill ----

    @Test
    void fulfillSetsCopyAsideEndsReservationAndNotifiesMember() {
        reservation.fulfill(copy);

        assertFalse(reservation.isActive());
        assertTrue(reservation.isFulfilled());
        assertSame(copy, reservation.getFulfilledBy().orElseThrow());
        assertEquals(CopyStatus.RESERVED, copy.getStatus());
        assertEquals(0, book.availableCopies());

        assertEquals(1, notifier.sent.size());
        RecordingNotifier.Sent sent = notifier.sent.get(0);
        assertSame(alice, sent.member());
        assertTrue(sent.message().contains("Effective Java"));
        assertTrue(sent.message().contains(copy.getCopyId()));
    }

    @Test
    void fulfillWithCopyOfAnotherBookThrows() {
        BookCopy otherCopy = TestBooks.book("978-0132350884", "Clean Code", "Robert C. Martin", 2008)
                .getCopies().get(0);

        assertThrows(IllegalArgumentException.class, () -> reservation.fulfill(otherCopy));
        assertTrue(reservation.isActive());
        assertEquals(CopyStatus.AVAILABLE, otherCopy.getStatus());
        assertTrue(notifier.sent.isEmpty());
    }

    @Test
    void fulfillWithNullCopyThrows() {
        assertThrows(IllegalArgumentException.class, () -> reservation.fulfill(null));
        assertTrue(reservation.isActive());
    }

    @ParameterizedTest(name = "[{index}] copy {0} cannot fulfill")
    @EnumSource(value = CopyStatus.class, mode = EXCLUDE, names = "AVAILABLE")
    void fulfillWithUnavailableCopyThrowsAndKeepsReservationActive(CopyStatus status) {
        BookCopyTest.bringTo(copy, status);

        assertThrows(IllegalStateException.class, () -> reservation.fulfill(copy));
        assertTrue(reservation.isActive());
        assertEquals(status, copy.getStatus());
        assertTrue(notifier.sent.isEmpty());
    }

    @Test
    void fulfillCancelledReservationThrows() {
        reservation.cancel();

        assertThrows(IllegalStateException.class, () -> reservation.fulfill(copy));
        assertEquals(CopyStatus.AVAILABLE, copy.getStatus());
        assertTrue(notifier.sent.isEmpty());
    }

    @Test
    void fulfillTwiceThrows() {
        BookCopy secondCopy = book.addCopy("978-0134685991-2");
        reservation.fulfill(copy);

        assertThrows(IllegalStateException.class, () -> reservation.fulfill(secondCopy));
        assertEquals(CopyStatus.AVAILABLE, secondCopy.getStatus());
        assertEquals(1, notifier.sent.size());
    }

    @Test
    void reservedCopyCanBeBorrowedOnceReleased() {
        reservation.fulfill(copy);
        assertThrows(IllegalStateException.class, copy::markBorrowed);

        copy.releaseReservation();
        copy.markBorrowed();

        assertEquals(CopyStatus.BORROWED, copy.getStatus());
    }

    @Test
    void emailNotifierCanBeInjected() {
        var output = new ByteArrayOutputStream();
        Notifier email = new EmailNotifier("smtp.example.com",
                new PrintStream(output, true, StandardCharsets.UTF_8));
        Reservation viaEmail = new Reservation("R2", alice, book, CREATED_AT, email);

        viaEmail.fulfill(copy);

        String printed = output.toString(StandardCharsets.UTF_8);
        assertTrue(printed.contains("alice@example.com"));
        assertTrue(printed.contains("Effective Java"));
    }
}
