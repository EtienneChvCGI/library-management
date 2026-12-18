package com.example.library;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.params.provider.EnumSource.Mode.EXCLUDE;

class ReservationTest {

    private static final LocalDate CREATED_AT = LocalDate.of(2026, 1, 5);
    private static final LocalDateTime NOW = CREATED_AT.atStartOfDay();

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
    void cancelReadyReservationSucceedsWithoutNotificationAndLeavesTheCopyReserved() {   // annulation CA15, R9, K17
        reservation.fulfill(copy, NOW);
        int sentBefore = notifier.sent.size();

        reservation.cancel();

        assertEquals(ReservationStatus.CANCELLED, reservation.getStatus());
        assertFalse(reservation.isActive());
        assertEquals(CopyStatus.RESERVED, copy.getStatus());
        assertEquals(sentBefore, notifier.sent.size());
    }

    // ---- fulfill ----

    @Test
    void fulfillSetsCopyAsideEndsReservationAndNotifiesMember() {
        reservation.fulfill(copy, NOW);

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

        assertThrows(IllegalArgumentException.class, () -> reservation.fulfill(otherCopy, NOW));
        assertTrue(reservation.isActive());
        assertEquals(CopyStatus.AVAILABLE, otherCopy.getStatus());
        assertTrue(notifier.sent.isEmpty());
    }

    @Test
    void fulfillWithNullCopyThrows() {
        assertThrows(IllegalArgumentException.class, () -> reservation.fulfill(null, NOW));
        assertTrue(reservation.isActive());
    }

    @ParameterizedTest(name = "[{index}] copy {0} cannot fulfill")
    @EnumSource(value = CopyStatus.class, mode = EXCLUDE, names = "AVAILABLE")
    void fulfillWithUnavailableCopyThrowsAndKeepsReservationActive(CopyStatus status) {
        BookCopyTest.bringTo(copy, status);

        assertThrows(IllegalStateException.class, () -> reservation.fulfill(copy, NOW));
        assertTrue(reservation.isActive());
        assertEquals(status, copy.getStatus());
        assertTrue(notifier.sent.isEmpty());
    }

    @Test
    void fulfillCancelledReservationThrows() {
        reservation.cancel();

        assertThrows(IllegalStateException.class, () -> reservation.fulfill(copy, NOW));
        assertEquals(CopyStatus.AVAILABLE, copy.getStatus());
        assertTrue(notifier.sent.isEmpty());
    }

    @Test
    void fulfillTwiceThrows() {
        BookCopy secondCopy = book.addCopy("978-0134685991-2");
        reservation.fulfill(copy, NOW);

        assertThrows(IllegalStateException.class, () -> reservation.fulfill(secondCopy, NOW));
        assertEquals(CopyStatus.AVAILABLE, secondCopy.getStatus());
        assertEquals(1, notifier.sent.size());
    }

    @Test
    void reservedCopyCanBeBorrowedOnceReleased() {
        reservation.fulfill(copy, NOW);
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

        viaEmail.fulfill(copy, NOW);

        String printed = output.toString(StandardCharsets.UTF_8);
        assertTrue(printed.contains("alice@example.com"));
        assertTrue(printed.contains("Effective Java"));
    }

    // =====================================================================
    // Status, pickup deadline and expiration (spec reservation-file-attente)
    // =====================================================================

    /** readyAt = NOW, so the pickup deadline is NOW + 72 h = 2026-01-08T00:00. */
    private static final LocalDateTime DEADLINE = LocalDateTime.of(2026, 1, 8, 0, 0);

    /** Brings the reservation to a status through its public (or package-private) transitions. */
    static void bringTo(Reservation reservation, BookCopy copy, ReservationStatus status) {
        switch (status) {
            case WAITING -> { }
            case READY -> reservation.fulfill(copy, NOW);
            case COLLECTED -> {
                reservation.fulfill(copy, NOW);
                reservation.markCollected();
            }
            case CANCELLED -> reservation.cancel();
            case EXPIRED -> {
                reservation.fulfill(copy, NOW);
                reservation.expire(DEADLINE.plusMinutes(1));
            }
        }
    }

    enum Action { FULFILL, CANCEL, COLLECT, EXPIRE }

    @Nested
    class StatusAndPickupDeadline {

        @Test
        void pickupDelayIs72Hours() {                                               // CA3
            assertEquals(Duration.ofHours(72), Reservation.PICKUP_DELAY);
        }

        @Test
        void newReservationIsWaitingWithoutReadyAtOrDeadline() {                    // CA1
            assertEquals(ReservationStatus.WAITING, reservation.getStatus());
            assertTrue(reservation.isActive());
            assertFalse(reservation.isFulfilled());
            assertTrue(reservation.getReadyAt().isEmpty());
            assertTrue(reservation.getPickupDeadline().isEmpty());
        }

        @Test
        void fulfillMakesReservationReadyWithA72HourDeadlineAndNotifiesOnce() {     // CA2, R10
            LocalDateTime readyAt = LocalDateTime.of(2026, 1, 5, 10, 30);

            reservation.fulfill(copy, readyAt);

            assertAll(
                    () -> assertEquals(ReservationStatus.READY, reservation.getStatus()),
                    () -> assertEquals(CopyStatus.RESERVED, copy.getStatus()),
                    () -> assertEquals(readyAt, reservation.getReadyAt().orElseThrow()),
                    () -> assertEquals(LocalDateTime.of(2026, 1, 8, 10, 30), reservation.getPickupDeadline().orElseThrow()),
                    () -> assertEquals(1, notifier.sent.size()));
            String message = notifier.sent.get(0).message();
            assertTrue(message.contains("Effective Java"), message);
            assertTrue(message.contains(copy.getCopyId()), message);
            assertTrue(message.contains("2026-01-08T10:30"), message);
        }

        @ParameterizedTest(name = "[{index}] {0}: active={1}, fulfilled={2}, readyAt present={3}")
        @CsvSource({
                "WAITING,   true,  false, false",
                "READY,     false, true,  true",
                "COLLECTED, false, true,  true",
                "CANCELLED, false, false, false",
                "EXPIRED,   false, true,  true"
        })
        void activeAndFulfilledFlagsFollowTheStatus(ReservationStatus status, boolean active,       // R2
                                                    boolean fulfilled, boolean hasReadyAt) {
            bringTo(reservation, copy, status);

            assertEquals(status, reservation.getStatus());
            assertEquals(active, reservation.isActive());
            assertEquals(fulfilled, reservation.isFulfilled());
            assertEquals(hasReadyAt, reservation.getReadyAt().isPresent());
            assertEquals(hasReadyAt, reservation.getPickupDeadline().isPresent());
        }

        @ParameterizedTest(name = "[{index}] {0} --{1}--> {2}")
        @CsvSource({
                "WAITING,   FULFILL, READY",
                "WAITING,   CANCEL,  CANCELLED",
                "WAITING,   COLLECT, ISE",
                "WAITING,   EXPIRE,  ISE",
                "READY,     FULFILL, ISE",
                "READY,     CANCEL,  CANCELLED",     // annulation CA15
                "READY,     COLLECT, COLLECTED",
                "READY,     EXPIRE,  EXPIRED",
                "COLLECTED, FULFILL, ISE",
                "COLLECTED, CANCEL,  ISE",
                "COLLECTED, COLLECT, ISE",
                "COLLECTED, EXPIRE,  ISE",
                "CANCELLED, FULFILL, ISE",
                "CANCELLED, CANCEL,  ISE",
                "CANCELLED, COLLECT, ISE",
                "CANCELLED, EXPIRE,  ISE",
                "EXPIRED,   FULFILL, ISE",
                "EXPIRED,   CANCEL,  ISE",
                "EXPIRED,   COLLECT, ISE",
                "EXPIRED,   EXPIRE,  ISE"
        })
        void statusFollowsExactlyTheAllowedTransitions(ReservationStatus from, Action action, String expected) {  // CA18, CA4, C15, C18
            BookCopy spare = book.addCopy("978-0134685991-2");
            bringTo(reservation, copy, from);
            CopyStatus copyBefore = copy.getStatus();
            int sentBefore = notifier.sent.size();
            Runnable transition = switch (action) {
                case FULFILL -> () -> reservation.fulfill(spare, DEADLINE);
                case CANCEL -> reservation::cancel;
                case COLLECT -> reservation::markCollected;
                case EXPIRE -> () -> reservation.expire(DEADLINE.plusMinutes(1));
            };

            if (expected.equals("ISE")) {
                assertThrows(IllegalStateException.class, transition::run);
                assertEquals(from, reservation.getStatus());
                assertEquals(copyBefore, copy.getStatus());
                assertEquals(CopyStatus.AVAILABLE, spare.getStatus());
                assertEquals(sentBefore, notifier.sent.size());
            } else {
                transition.run();
                assertEquals(ReservationStatus.valueOf(expected), reservation.getStatus());
            }
        }

        @ParameterizedTest(name = "[{index}] now = deadline {0} min -> expired={1}")
        @CsvSource({
                "-4320, false",     // readyAt itself
                "-1,    false",
                "0,     false",     // exactly at the deadline: still collectable
                "1,     true"
        })
        void isExpiredAtUsesAStrictBound(long minutes, boolean expired) {           // R8, CA10
            reservation.fulfill(copy, NOW);

            assertEquals(expired, reservation.isExpiredAt(DEADLINE.plusMinutes(minutes)));
        }

        @ParameterizedTest(name = "[{index}] {0} is never expired")
        @EnumSource(value = ReservationStatus.class, mode = EXCLUDE, names = "READY")
        void onlyAReadyReservationCanBeExpired(ReservationStatus status) {
            bringTo(reservation, copy, status);

            assertFalse(reservation.isExpiredAt(DEADLINE.plusYears(1)));
        }

        @ParameterizedTest(name = "[{index}] expire at deadline {0} min -> ISE")
        @CsvSource({"-4320", "-1", "0"})
        void expireBeforeOrAtTheDeadlineThrows(long minutes) {                      // C18
            reservation.fulfill(copy, NOW);

            assertThrows(IllegalStateException.class, () -> reservation.expire(DEADLINE.plusMinutes(minutes)));
            assertEquals(ReservationStatus.READY, reservation.getStatus());
            assertEquals(CopyStatus.RESERVED, copy.getStatus());
            assertEquals(1, notifier.sent.size());
        }

        @Test
        void expireEndsTheReservationNotifiesTheMemberAndLeavesTheCopyAlone() {     // R9, R10
            reservation.fulfill(copy, NOW);

            reservation.expire(DEADLINE.plusMinutes(1));

            assertEquals(ReservationStatus.EXPIRED, reservation.getStatus());
            assertFalse(reservation.isActive());
            assertTrue(reservation.isFulfilled());
            assertSame(copy, reservation.getFulfilledBy().orElseThrow());
            assertEquals(CopyStatus.RESERVED, copy.getStatus());
            assertEquals(NOW, reservation.getReadyAt().orElseThrow());
            assertEquals(DEADLINE, reservation.getPickupDeadline().orElseThrow());
            assertEquals(2, notifier.sent.size());
            RecordingNotifier.Sent expiry = notifier.sent.get(1);
            assertSame(alice, expiry.member());
            assertTrue(expiry.message().contains("Effective Java"), expiry.message());
        }

        @Test
        void markCollectedDoesNotNotifyNorTouchTheCopy() {
            reservation.fulfill(copy, NOW);

            reservation.markCollected();

            assertEquals(ReservationStatus.COLLECTED, reservation.getStatus());
            assertEquals(CopyStatus.RESERVED, copy.getStatus());
            assertEquals(1, notifier.sent.size());
        }

        @Test
        void nullMomentThrowsIllegalArgument() {                                    // C17, CA4
            assertThrows(IllegalArgumentException.class, () -> reservation.fulfill(copy, null));
            assertEquals(ReservationStatus.WAITING, reservation.getStatus());
            assertEquals(CopyStatus.AVAILABLE, copy.getStatus());
            assertThrows(IllegalArgumentException.class, () -> reservation.isExpiredAt(null));

            reservation.fulfill(copy, NOW);

            assertThrows(IllegalArgumentException.class, () -> reservation.expire(null));
            assertEquals(ReservationStatus.READY, reservation.getStatus());
            assertEquals(1, notifier.sent.size());
        }

        @Test
        void reservationCancelledWhileReadyKeepsItsHistory() {                      // annulation CA5, R7, CA15
            reservation.fulfill(copy, NOW);

            reservation.cancel();

            assertAll(
                    () -> assertEquals(ReservationStatus.CANCELLED, reservation.getStatus()),
                    () -> assertFalse(reservation.isActive()),
                    () -> assertTrue(reservation.isFulfilled()),
                    () -> assertSame(copy, reservation.getFulfilledBy().orElseThrow()),
                    () -> assertEquals(NOW, reservation.getReadyAt().orElseThrow()),
                    () -> assertEquals(DEADLINE, reservation.getPickupDeadline().orElseThrow()),
                    () -> assertFalse(reservation.isExpiredAt(DEADLINE.plusYears(1))),
                    () -> assertEquals(CopyStatus.RESERVED, copy.getStatus()),
                    () -> assertEquals(1, notifier.sent.size()));
            assertThrows(IllegalStateException.class, reservation::cancel);
            assertEquals(ReservationStatus.CANCELLED, reservation.getStatus());
        }
    }
}
