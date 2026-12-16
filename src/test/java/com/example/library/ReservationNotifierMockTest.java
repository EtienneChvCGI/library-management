package com.example.library;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.params.provider.EnumSource.Mode.EXCLUDE;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.*;

/**
 * The Notifier is a Mockito mock: it must be called exactly once, with the reserving member,
 * when a reservation is fulfilled, and never in any other case.
 */
@ExtendWith(MockitoExtension.class)
class ReservationNotifierMockTest {

    private static final LocalDate CREATED_AT = LocalDate.of(2026, 1, 5);

    @Mock
    private Notifier notifier;

    private Member alice;
    private Book book;
    private BookCopy copy;
    private Reservation reservation;

    @BeforeEach
    void setUp() {
        alice = new RegularMember("M1", "Alice", "alice@example.com");
        book = TestBooks.book("978-0134685991", "Effective Java", "Joshua Bloch", 2018);
        copy = book.getCopies().get(0);
        reservation = new Reservation("R1", alice, book, CREATED_AT, notifier);
    }

    // ---- the one case where the member is notified ----

    @Test
    void fulfillNotifiesTheReservingMemberExactlyOnce() {
        reservation.fulfill(copy);

        verify(notifier, times(1)).send(same(alice), contains("Effective Java"));
        verifyNoMoreInteractions(notifier);
    }

    @Test
    void notificationMessageNamesTheCopySetAside() {
        ArgumentCaptor<String> message = ArgumentCaptor.forClass(String.class);

        reservation.fulfill(copy);

        verify(notifier).send(same(alice), message.capture());
        assertTrue(message.getValue().contains(copy.getCopyId()));
    }

    @Test
    void onlyTheReservingMemberIsNotified() {
        Member bob = new RegularMember("M2", "Bob", "bob@example.com");
        BookCopy secondCopy = book.addCopy("978-0134685991-2");
        Reservation bobsReservation = new Reservation("R2", bob, book, CREATED_AT, notifier);

        reservation.fulfill(copy);

        verify(notifier).send(same(alice), any());
        verify(notifier, never()).send(same(bob), any());

        bobsReservation.fulfill(secondCopy);

        verify(notifier).send(same(bob), any());
        verify(notifier, times(2)).send(any(), any());
    }

    @Test
    void fulfillThenFailedSecondFulfillStillNotifiesOnlyOnce() {
        BookCopy secondCopy = book.addCopy("978-0134685991-2");
        reservation.fulfill(copy);

        assertThrows(IllegalStateException.class, () -> reservation.fulfill(secondCopy));

        verify(notifier, times(1)).send(any(), any());
    }

    // ---- with a mocked copy: when(...) drives its answers ----

    @Test
    void fulfillWithMockedCopyReservesItAndNotifies() {
        BookCopy mockedCopy = mock(BookCopy.class);
        when(mockedCopy.getBook()).thenReturn(book);
        when(mockedCopy.getCopyId()).thenReturn("C-MOCK");

        reservation.fulfill(mockedCopy);

        verify(mockedCopy).markReserved();
        verify(notifier, times(1)).send(same(alice), contains("C-MOCK"));
    }

    @Test
    void mockedCopyThatCannotBeReservedPreventsNotification() {
        BookCopy mockedCopy = mock(BookCopy.class);
        when(mockedCopy.getBook()).thenReturn(book);
        doThrow(new IllegalStateException("not available")).when(mockedCopy).markReserved();

        assertThrows(IllegalStateException.class, () -> reservation.fulfill(mockedCopy));

        assertTrue(reservation.isActive());
        verifyNoInteractions(notifier);
    }

    @Test
    void mockedCopyOfAnotherBookIsRejectedWithoutNotification() {
        Book otherBook = TestBooks.book("978-0132350884", "Clean Code", "Robert C. Martin", 2008);
        BookCopy mockedCopy = mock(BookCopy.class);
        when(mockedCopy.getBook()).thenReturn(otherBook);
        when(mockedCopy.getCopyId()).thenReturn("C-OTHER");

        assertThrows(IllegalArgumentException.class, () -> reservation.fulfill(mockedCopy));

        verify(mockedCopy, never()).markReserved();
        verifyNoInteractions(notifier);
    }

    // ---- every other case: the notifier is never called ----

    @Test
    void creatingAReservationDoesNotNotify() {
        verifyNoInteractions(notifier);
    }

    @Test
    void cancelDoesNotNotify() {
        reservation.cancel();

        verify(notifier, never()).send(any(), any());
    }

    @Test
    void failedSecondCancelDoesNotNotify() {
        reservation.cancel();

        assertThrows(IllegalStateException.class, reservation::cancel);

        verifyNoInteractions(notifier);
    }

    @Test
    void fulfillCancelledReservationDoesNotNotify() {
        reservation.cancel();

        assertThrows(IllegalStateException.class, () -> reservation.fulfill(copy));

        verifyNoInteractions(notifier);
    }

    @Test
    void fulfillWithCopyOfAnotherBookDoesNotNotify() {
        BookCopy otherCopy = TestBooks.book("978-0132350884", "Clean Code", "Robert C. Martin", 2008)
                .getCopies().get(0);

        assertThrows(IllegalArgumentException.class, () -> reservation.fulfill(otherCopy));

        verifyNoInteractions(notifier);
    }

    @Test
    void fulfillWithNullCopyDoesNotNotify() {
        assertThrows(IllegalArgumentException.class, () -> reservation.fulfill(null));

        verifyNoInteractions(notifier);
    }

    @ParameterizedTest(name = "[{index}] copy {0}: no notification")
    @EnumSource(value = CopyStatus.class, mode = EXCLUDE, names = "AVAILABLE")
    void fulfillWithUnavailableCopyDoesNotNotify(CopyStatus status) {
        BookCopyTest.bringTo(copy, status);

        assertThrows(IllegalStateException.class, () -> reservation.fulfill(copy));

        verifyNoInteractions(notifier);
    }
}
