package com.example.library;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.*;

/**
 * Library scenarios with a {@link MutableClock} (time passes inside a test) and a Mockito mock
 * of the {@link Notifier}.
 */
@ExtendWith(MockitoExtension.class)
class LibraryTest {

    private static final LocalDate START = LocalDate.of(2026, 1, 5);
    private static final LocalDate DUE = LocalDate.of(2026, 1, 19);   // START + 14 days

    @Mock
    private Notifier notifier;

    private MutableClock clock;
    private Library library;
    private Librarian librarian;

    private Book effectiveJava;
    private Book puzzlers;
    private Book cleanCode;
    private Book stranger;

    private Member alice;   // Regular, 3 loans
    private Member sam;     // Student, 5 loans
    private Member paul;    // Premium, 10 loans

    @BeforeEach
    void setUp() {
        clock = new MutableClock(START);
        library = new Library("Médiathèque", LoanPolicy.standard(), new StandardFineCalculator(), notifier, clock);
        librarian = new Librarian("B1", "Claire", library);

        effectiveJava = TestBooks.book("978-0134685991", "Effective Java", "Joshua Bloch", 2018);
        puzzlers = TestBooks.book("978-0321336781", "Java Puzzlers", "Joshua Bloch", 2005);
        cleanCode = TestBooks.book("978-0132350884", "Clean Code", "Robert C. Martin", 2008);
        stranger = new Book("978-2070360024", "L'Étranger", 1942,
                new Author("A9", "Albert Camus", 1913), new Category("ROM", "Roman"));
        stranger.addCopy("978-2070360024-1");
        List.of(effectiveJava, puzzlers, cleanCode, stranger).forEach(library::addBook);

        alice = new RegularMember("M1", "Alice", "alice@example.com");
        sam = new StudentMember("M2", "Sam", "sam@univ.fr", "Université de Nantes");
        paul = new PremiumMember("M3", "Paul", "paul@example.com", LocalDate.of(2027, 12, 31));
        List.of(alice, sam, paul).forEach(library::registerMember);
    }

    private static String copyIdOf(Book book) {
        return book.getCopies().get(0).getCopyId();
    }

    // =====================================================================
    // Borrowing
    // =====================================================================

    @Nested
    class Borrow {

        @Test
        void validBorrowCreatesActiveLoanDueIn14Days() {
            Loan loan = library.borrow("978-0134685991", "M1");

            assertSame(alice, loan.getMember());
            assertSame(effectiveJava, loan.getCopy().getBook());
            assertEquals(START, loan.getBorrowedAt());
            assertEquals(DUE, loan.getDueDate());
            assertEquals(LoanStatus.ACTIVE, loan.getStatus());
            assertEquals(CopyStatus.BORROWED, loan.getCopy().getStatus());
            assertEquals(List.of(effectiveJava), alice.getBorrowedBooks());
            assertEquals(List.of(loan), library.getActiveLoans());
            verifyNoInteractions(notifier);
        }

        @Test
        void borrowDateFollowsTheClock() {
            clock.advanceDays(10);

            Loan loan = library.borrow("978-0134685991", "M1");

            assertEquals(START.plusDays(10), loan.getBorrowedAt());
            assertEquals(DUE.plusDays(10), loan.getDueDate());
        }

        @Test
        void unknownBookThrows() {
            assertThrows(IllegalArgumentException.class, () -> library.borrow("000-0000000000", "M1"));
            assertTrue(library.getLoans().isEmpty());
            verifyNoInteractions(notifier);
        }

        @Test
        void unknownMemberThrows() {
            assertThrows(IllegalArgumentException.class, () -> library.borrow("978-0134685991", "M9"));
            assertEquals(1, effectiveJava.availableCopies());
        }

        @Test
        void noCopyAvailableThrows() {
            library.borrow("978-0134685991", "M1");

            IllegalStateException e = assertThrows(IllegalStateException.class,
                    () -> library.borrow("978-0134685991", "M2"));

            assertTrue(e.getMessage().contains("reserve"));
            assertTrue(sam.getBorrowedBooks().isEmpty());
            assertEquals(1, library.getLoans().size());
        }

        @Test
        void memberCanHoldTwoCopiesOfTheSameBook() {
            librarian.addCopy(effectiveJava);

            Loan first = library.borrow("978-0134685991", "M1");
            Loan second = library.borrow("978-0134685991", "M1");

            assertNotSame(first.getCopy(), second.getCopy());
            assertEquals(List.of(effectiveJava, effectiveJava), alice.getBorrowedBooks());
            assertEquals(0, effectiveJava.availableCopies());
        }

        @ParameterizedTest(name = "[{index}] {0}: limit of maxLoans() reached")
        @EnumSource(MembershipType.class)
        void limitReachedThrows(MembershipType type) {
            Member member = TestMembers.create(type);
            library.registerMember(member);
            for (int i = 0; i <= member.maxLoans(); i++) {
                library.addBook(TestBooks.book("isbn-" + i, "Title " + i, "Author", 2000));
            }
            for (int i = 0; i < member.maxLoans(); i++) {
                library.borrow("isbn-" + i, member.getId());
            }

            IllegalStateException e = assertThrows(IllegalStateException.class,
                    () -> library.borrow("isbn-" + member.maxLoans(), member.getId()));

            assertTrue(e.getMessage().contains("limit"));
            assertEquals(member.maxLoans(), member.getBorrowedBooks().size());
        }

        @Test
        void stricterPolicyLimitWinsOverMemberLimit() {
            Library strict = new Library("Annexe", new LoanPolicy(2, 14, 2), new StandardFineCalculator(), notifier, clock);
            strict.registerMember(paul);   // Premium: 10
            for (int i = 0; i < 3; i++) {
                strict.addBook(TestBooks.book("isbn-" + i, "Title " + i, "Author", 2000));
            }
            strict.borrow("isbn-0", "M3");
            strict.borrow("isbn-1", "M3");

            assertThrows(IllegalStateException.class, () -> strict.borrow("isbn-2", "M3"));
        }

        @Test
        void unpaidFineThrowsUntilItIsCollected() {
            Loan loan = library.borrow("978-0134685991", "M1");
            clock.setToday(DUE.plusDays(6));                   // 6 days late: 1.20
            library.giveBack(copyIdOf(effectiveJava));

            IllegalStateException e = assertThrows(IllegalStateException.class,
                    () -> library.borrow("978-0132350884", "M1"));
            assertTrue(e.getMessage().contains("unpaid"));
            assertEquals(new BigDecimal("1.20"), alice.unpaidFines());

            librarian.collectFine(loan.getFine().orElseThrow());

            assertNotNull(library.borrow("978-0132350884", "M1"));
        }
    }

    // =====================================================================
    // Returning
    // =====================================================================

    @Nested
    class GiveBack {

        @Test
        void returnOnTimeClosesLoanWithoutFineOrNotification() {
            Loan loan = library.borrow("978-0134685991", "M1");
            clock.setToday(DUE);

            Loan closed = library.giveBack(copyIdOf(effectiveJava));

            assertSame(loan, closed);
            assertEquals(LoanStatus.RETURNED, loan.getStatus());
            assertEquals(DUE, loan.getReturnedAt());
            assertTrue(loan.getFine().isEmpty());
            assertEquals(Money.ZERO, alice.unpaidFines());
            assertEquals(CopyStatus.AVAILABLE, loan.getCopy().getStatus());
            assertTrue(alice.getBorrowedBooks().isEmpty());
            verifyNoInteractions(notifier);
        }

        @ParameterizedTest(name = "[{index}] {0} days late -> fine {1}")
        @CsvSource({
                "1,   0.20",
                "10,  2.00",
                "100, 10.00"
        })
        void lateReturnCreatesFine(int daysLate, BigDecimal expectedFine) {
            Loan loan = library.borrow("978-0134685991", "M1");
            clock.setToday(DUE.plusDays(daysLate));

            library.giveBack(copyIdOf(effectiveJava));

            Fine fine = loan.getFine().orElseThrow();
            assertEquals(expectedFine, fine.getAmount());
            assertFalse(fine.isPaid());
            assertEquals(expectedFine, alice.unpaidFines());
            assertEquals(DUE.plusDays(daysLate), loan.getReturnedAt());
            verifyNoInteractions(notifier);
        }

        @Test
        void returnWithActiveReservationSetsCopyAsideAndNotifiesTheWaitingMember() {
            library.borrow("978-0134685991", "M1");
            Reservation reservation = library.reserve("978-0134685991", "M2");
            verifyNoInteractions(notifier);

            library.giveBack(copyIdOf(effectiveJava));

            verify(notifier, times(1)).send(same(sam), contains("Effective Java"));
            verifyNoMoreInteractions(notifier);
            assertTrue(reservation.isFulfilled());
            assertEquals(CopyStatus.RESERVED, effectiveJava.getCopies().get(0).getStatus());
        }

        @Test
        void oldestReservationIsServedFirst() {
            library.borrow("978-0134685991", "M1");
            library.reserve("978-0134685991", "M2");
            Reservation paulsReservation = library.reserve("978-0134685991", "M3");

            library.giveBack(copyIdOf(effectiveJava));

            verify(notifier).send(same(sam), any());
            verify(notifier, never()).send(same(paul), any());
            assertTrue(paulsReservation.isActive());
        }

        @Test
        void cancelledReservationIsSkipped() {
            library.borrow("978-0134685991", "M1");
            library.reserve("978-0134685991", "M2").cancel();
            library.reserve("978-0134685991", "M3");

            library.giveBack(copyIdOf(effectiveJava));

            verify(notifier).send(same(paul), any());
            verify(notifier, never()).send(same(sam), any());
        }

        @Test
        void copySetAsideCanOnlyBeBorrowedByTheNotifiedMember() {
            library.borrow("978-0134685991", "M1");
            library.reserve("978-0134685991", "M2");
            library.giveBack(copyIdOf(effectiveJava));

            assertThrows(IllegalStateException.class, () -> library.borrow("978-0134685991", "M3"));
            Loan samsLoan = library.borrow("978-0134685991", "M2");

            assertSame(effectiveJava.getCopies().get(0), samsLoan.getCopy());
            assertEquals(CopyStatus.BORROWED, samsLoan.getCopy().getStatus());
        }

        @Test
        void lateReturnWithReservationCreatesFineAndNotifies() {
            Loan loan = library.borrow("978-0134685991", "M1");
            library.reserve("978-0134685991", "M2");
            clock.setToday(DUE.plusDays(10));

            library.giveBack(copyIdOf(effectiveJava));

            assertEquals(new BigDecimal("2.00"), loan.getFine().orElseThrow().getAmount());
            verify(notifier).send(same(sam), any());
        }

        @Test
        void unknownCopyThrows() {
            assertThrows(IllegalArgumentException.class, () -> library.giveBack("no-such-copy"));
        }

        @Test
        void copyNotOnLoanThrows() {
            assertThrows(IllegalStateException.class, () -> library.giveBack(copyIdOf(effectiveJava)));
        }

        @Test
        void returningTwiceThrows() {
            library.borrow("978-0134685991", "M1");
            library.giveBack(copyIdOf(effectiveJava));

            assertThrows(IllegalStateException.class, () -> library.giveBack(copyIdOf(effectiveJava)));
        }
    }

    // =====================================================================
    // Renewing
    // =====================================================================

    @Nested
    class Renew {

        @Test
        void renewWithoutReservationPushesDueDateBy14Days() {
            library.borrow("978-0134685991", "M1");
            clock.advanceDays(10);

            Loan loan = library.renew(copyIdOf(effectiveJava));

            assertEquals(DUE.plusDays(14), loan.getDueDate());
            assertEquals(1, loan.getRenewals());
        }

        @Test
        void renewIsRefusedWhenTheBookHasAnActiveReservation() {
            Loan loan = library.borrow("978-0134685991", "M1");
            library.reserve("978-0134685991", "M2");

            IllegalStateException e = assertThrows(IllegalStateException.class,
                    () -> library.renew(copyIdOf(effectiveJava)));

            assertTrue(e.getMessage().contains("reserved"));
            assertEquals(DUE, loan.getDueDate());
            assertEquals(0, loan.getRenewals());
            verifyNoInteractions(notifier);
        }

        @Test
        void renewIsAllowedAgainOnceTheReservationIsCancelled() {
            Loan loan = library.borrow("978-0134685991", "M1");
            Reservation reservation = library.reserve("978-0134685991", "M2");
            assertThrows(IllegalStateException.class, () -> library.renew(copyIdOf(effectiveJava)));

            reservation.cancel();
            library.renew(copyIdOf(effectiveJava));

            assertEquals(DUE.plusDays(14), loan.getDueDate());
        }

        @Test
        void reservationOfAnotherBookDoesNotBlockRenewal() {
            library.borrow("978-0134685991", "M1");
            library.borrow("978-0132350884", "M3");
            library.reserve("978-0132350884", "M2");

            Loan loan = library.renew(copyIdOf(effectiveJava));

            assertEquals(1, loan.getRenewals());
        }

        @Test
        void renewTwiceThenThirdIsRefused() {
            Loan loan = library.borrow("978-0134685991", "M1");
            library.renew(copyIdOf(effectiveJava));
            library.renew(copyIdOf(effectiveJava));

            assertThrows(IllegalStateException.class, () -> library.renew(copyIdOf(effectiveJava)));
            assertEquals(DUE.plusDays(28), loan.getDueDate());
        }

        @Test
        void renewOverdueLoanIsRefused() {
            library.borrow("978-0134685991", "M1");
            clock.setToday(DUE.plusDays(1));

            assertThrows(IllegalStateException.class, () -> library.renew(copyIdOf(effectiveJava)));
        }

        @Test
        void renewCopyNotOnLoanOrUnknownThrows() {
            assertThrows(IllegalStateException.class, () -> library.renew(copyIdOf(effectiveJava)));
            assertThrows(IllegalArgumentException.class, () -> library.renew("no-such-copy"));
        }
    }

    // =====================================================================
    // Reserving
    // =====================================================================

    @Nested
    class Reserve {

        @Test
        void reserveWhenAllCopiesAreBorrowed() {
            library.borrow("978-0134685991", "M1");
            clock.advanceDays(3);

            Reservation reservation = library.reserve("978-0134685991", "M2");

            assertTrue(reservation.isActive());
            assertSame(sam, reservation.getMember());
            assertSame(effectiveJava, reservation.getBook());
            assertEquals(START.plusDays(3), reservation.getCreatedAt());
            assertEquals(List.of(reservation), library.getReservations());
            verifyNoInteractions(notifier);
        }

        @Test
        void reserveIsRefusedWhenACopyIsAvailable() {
            IllegalStateException e = assertThrows(IllegalStateException.class,
                    () -> library.reserve("978-0134685991", "M2"));

            assertTrue(e.getMessage().contains("borrow"));
            assertTrue(library.getReservations().isEmpty());
        }

        @Test
        void reserveIsRefusedWhenTheMemberAlreadyHasAnActiveReservationOnTheBook() {
            library.borrow("978-0134685991", "M1");
            library.reserve("978-0134685991", "M2");

            assertThrows(IllegalStateException.class, () -> library.reserve("978-0134685991", "M2"));
            assertEquals(1, library.getReservations().size());
        }

        @Test
        void anotherMemberCanStillReserveTheSameBook() {
            library.borrow("978-0134685991", "M1");
            library.reserve("978-0134685991", "M2");

            assertNotNull(library.reserve("978-0134685991", "M3"));
            assertEquals(2, library.getReservations().size());
        }

        @Test
        void memberCanReserveAgainAfterCancelling() {
            library.borrow("978-0134685991", "M1");
            library.reserve("978-0134685991", "M2").cancel();

            assertTrue(library.reserve("978-0134685991", "M2").isActive());
        }

        @Test
        void reserveIsRefusedWhileACopyIsSetAsideForTheMember() {
            library.borrow("978-0134685991", "M1");
            library.reserve("978-0134685991", "M2");
            library.giveBack(copyIdOf(effectiveJava));

            assertThrows(IllegalStateException.class, () -> library.reserve("978-0134685991", "M2"));
        }

        @Test
        void reserveBookYouHoldIsRefused() {
            library.borrow("978-0134685991", "M1");

            assertThrows(IllegalStateException.class, () -> library.reserve("978-0134685991", "M1"));
        }

        @ParameterizedTest(name = "[{index}] isbn={0}, member={1}")
        @CsvSource({
                "000-0000000000, M2",
                "978-0134685991, M9"
        })
        void unknownBookOrMemberThrows(String isbn, String memberId) {
            library.borrow("978-0134685991", "M1");

            assertThrows(IllegalArgumentException.class, () -> library.reserve(isbn, memberId));
        }
    }

    // =====================================================================
    // Reminders
    // =====================================================================

    @Nested
    class Reminders {

        @ParameterizedTest(name = "[{index}] {0} days after borrowing: {1} reminder(s)")
        @CsvSource({
                "0,  0",
                "10, 0",   // due in 4 days
                "11, 1",   // due in 3 days
                "12, 1",   // due in 2 days
                "14, 1"    // due today
        })
        void reminderIsSentFromThreeDaysBeforeTheDueDate(int days, int expected) {
            library.borrow("978-0134685991", "M1");
            clock.advanceDays(days);

            assertEquals(expected, library.sendReminders());

            verify(notifier, times(expected)).send(same(alice), startsWith("Rappel"));
            verifyNoMoreInteractions(notifier);
        }

        @Test
        void overdueLoanGetsAnOverdueNotice() {
            library.borrow("978-0134685991", "M1");
            clock.setToday(DUE.plusDays(1));
            ArgumentCaptor<String> message = ArgumentCaptor.forClass(String.class);

            library.sendReminders();

            verify(notifier).send(same(alice), message.capture());
            assertTrue(message.getValue().startsWith("Retard"));
            assertTrue(message.getValue().contains(DUE.toString()));
        }

        @Test
        void closedLoanGetsNoReminder() {
            library.borrow("978-0134685991", "M1");
            library.giveBack(copyIdOf(effectiveJava));
            clock.advanceDays(30);

            assertEquals(0, library.sendReminders());
            verifyNoInteractions(notifier);
        }
    }

    // =====================================================================
    // Due-date reminders with the fine already due (docs/specs/rappel-echeance.md)
    // =====================================================================

    @Nested
    class DueReminders {

        private static final String ISBN = "978-0134685991";

        @Mock
        private FineCalculator mockedCalculator;

        private String overdueNotice(LocalDate dueDate, String amount) {
            return "Retard : « Effective Java » devait être rendu le " + dueDate
                    + ". Amende due à ce jour : " + amount + ".";
        }

        private String reminder(LocalDate dueDate) {
            return "Rappel : « Effective Java » est à rendre au plus tard le " + dueDate + ".";
        }

        // Criterion 12
        @Test
        void reminderWindowIsThreeDays() {
            assertEquals(3, Library.REMINDER_DAYS_BEFORE_DUE);
        }

        // Criteria 1 and 2
        @ParameterizedTest(name = "[{index}] due in {0} day(s): {1} message(s)")
        @CsvSource({
                "14, 0",   // borrow day
                "4,  0",
                "3,  1",
                "2,  1",
                "1,  1",
                "0,  1"    // due today: isOverdue is strict
        })
        void reminderWindowBoundaries(int daysBeforeDue, int expected) {
            library.borrow(ISBN, "M1");
            clock.setToday(DUE.minusDays(daysBeforeDue));

            assertEquals(expected, library.sendReminders());

            verify(notifier, times(expected)).send(same(alice), eq(reminder(DUE)));
            verifyNoMoreInteractions(notifier);
        }

        // Criteria 3 and 4 (plus the 1-day boundary)
        @ParameterizedTest(name = "[{index}] {0} day(s) late -> {1}")
        @CsvSource({
                "1,  0.20",
                "3,  0.60",
                "49, 9.80",
                "50, 10.00",
                "51, 10.00",
                "60, 10.00"
        })
        void overdueNoticeStatesTheFineDueToday(int daysLate, String expectedAmount) {
            library.borrow(ISBN, "M1");
            clock.setToday(DUE.plusDays(daysLate));
            ArgumentCaptor<String> message = ArgumentCaptor.forClass(String.class);

            assertEquals(1, library.sendReminders());

            verify(notifier).send(same(alice), message.capture());
            verifyNoMoreInteractions(notifier);
            assertAll(
                    () -> assertTrue(message.getValue().startsWith("Retard")),
                    () -> assertTrue(message.getValue().contains("Effective Java")),
                    () -> assertTrue(message.getValue().contains(DUE.toString())),
                    () -> assertTrue(message.getValue().contains(expectedAmount)),
                    () -> assertEquals(overdueNotice(DUE, expectedAmount), message.getValue()));
        }

        // Criterion 5
        @Test
        void mockedCalculatorGetsTheExactDaysLateAndItsAmountIsShownAsIs() {
            Library mocked = new Library("M", LoanPolicy.standard(), mockedCalculator, notifier, clock);
            mocked.addBook(TestBooks.book("isbn-0", "Effective Java", "Joshua Bloch", 2018));
            mocked.registerMember(alice);
            mocked.borrow("isbn-0", "M1");
            clock.setToday(DUE.plusDays(3));
            when(mockedCalculator.compute(3L)).thenReturn(new BigDecimal("1.234"));

            assertEquals(1, mocked.sendReminders());

            verify(mockedCalculator).compute(3L);
            verifyNoMoreInteractions(mockedCalculator);
            verify(notifier).send(same(alice), eq(overdueNotice(DUE, "1.234")));
        }

        // Edge case: calculator returning zero still sends the overdue notice
        @Test
        void overdueNoticeIsSentEvenWhenTheCalculatorReturnsZero() {
            Library mocked = new Library("M", LoanPolicy.standard(), mockedCalculator, notifier, clock);
            mocked.addBook(TestBooks.book("isbn-0", "Effective Java", "Joshua Bloch", 2018));
            mocked.registerMember(alice);
            Loan loan = mocked.borrow("isbn-0", "M1");
            clock.setToday(DUE.plusDays(5));
            when(mockedCalculator.compute(5L)).thenReturn(new BigDecimal("0.00"));

            assertEquals(1, mocked.sendReminders());

            verify(notifier).send(same(alice), eq(overdueNotice(DUE, "0.00")));
            assertTrue(loan.getFine().isEmpty());
        }

        @Test
        void reminderBeforeTheDueDateDoesNotCallTheCalculator() {
            Library mocked = new Library("M", LoanPolicy.standard(), mockedCalculator, notifier, clock);
            mocked.addBook(TestBooks.book("isbn-0", "Effective Java", "Joshua Bloch", 2018));
            mocked.registerMember(alice);
            mocked.borrow("isbn-0", "M1");
            clock.setToday(DUE);

            assertEquals(1, mocked.sendReminders());

            verifyNoInteractions(mockedCalculator);
            verify(notifier).send(same(alice), eq(reminder(DUE)));
        }

        // Criterion 6
        @Test
        void returnedLoanGetsNoMessageEvenLongAfterItsDueDate() {
            library.borrow(ISBN, "M1");
            clock.setToday(DUE.minusDays(1));
            library.giveBack(copyIdOf(effectiveJava));
            clock.setToday(DUE.plusDays(10));

            assertEquals(0, library.sendReminders());
            verifyNoInteractions(notifier);
        }

        // Criterion 7
        @ParameterizedTest(name = "[{index}] lost copy, {0} day(s) relative to the due date")
        @ValueSource(ints = {-2, 0, 5})
        void activeLoanWhoseCopyIsLostIsSkippedAndNotCounted(int offset) {
            Loan loan = library.borrow(ISBN, "M1");
            loan.getCopy().markLost();
            clock.setToday(DUE.plusDays(offset));

            assertEquals(0, library.sendReminders());

            verifyNoInteractions(notifier);
            assertEquals(LoanStatus.ACTIVE, loan.getStatus());
        }

        @Test
        void lostCopyDoesNotHideTheOtherLoansOfTheMember() {
            Loan lost = library.borrow(ISBN, "M1");
            library.borrow("978-0132350884", "M1");
            lost.getCopy().markLost();
            clock.setToday(DUE.plusDays(1));

            assertEquals(1, library.sendReminders());

            verify(notifier).send(same(alice), contains("Clean Code"));
            verifyNoMoreInteractions(notifier);
        }

        // Criterion 8
        @Test
        void onlyTheReminderAndTheOverdueLoansAreNotified() {
            library.borrow(ISBN, "M2");                                     // Sam: due day 14
            library.borrow("978-0321336781", "M3");                         // Paul: returned below
            library.giveBack(copyIdOf(puzzlers));
            clock.advanceDays(3);
            library.borrow("978-0132350884", "M1");                         // Alice: due day 17
            clock.advanceDays(7);
            library.borrow("978-2070360024", "M1");                         // Alice: due day 24
            clock.setToday(DUE.plusDays(1));                                // day 15

            assertEquals(2, library.sendReminders());

            verify(notifier).send(same(sam), eq(overdueNotice(DUE, "0.20")));
            verify(notifier).send(same(alice), startsWith("Rappel : « Clean Code »"));
            verify(notifier, times(2)).send(any(), any());
            verifyNoMoreInteractions(notifier);
        }

        @Test
        void oneMessagePerLoanForAMemberWithSeveralLoans() {
            library.borrow(ISBN, "M1");
            library.borrow("978-0132350884", "M1");
            clock.setToday(DUE.minusDays(1));

            assertEquals(2, library.sendReminders());

            verify(notifier).send(same(alice), contains("Effective Java"));
            verify(notifier).send(same(alice), contains("Clean Code"));
            verifyNoMoreInteractions(notifier);
        }

        // Criterion 9
        @Test
        void twoCallsOnTheSameDayEachSendTheirMessages() {
            library.borrow(ISBN, "M1");
            clock.setToday(DUE.plusDays(3));

            assertEquals(1, library.sendReminders());
            assertEquals(1, library.sendReminders());

            verify(notifier, times(2)).send(same(alice), eq(overdueNotice(DUE, "0.60")));
            verifyNoMoreInteractions(notifier);
        }

        // Criterion 10
        @ParameterizedTest(name = "[{index}] {0} day(s) relative to the due date")
        @ValueSource(ints = {-3, 0, 3, 60})
        void sendingRemindersChangesNoState(int offset) {
            Loan loan = library.borrow(ISBN, "M1");
            clock.setToday(DUE.plusDays(offset));

            library.sendReminders();

            assertAll(
                    () -> assertTrue(loan.getFine().isEmpty()),
                    () -> assertEquals(0, alice.unpaidFines().compareTo(BigDecimal.ZERO)),
                    () -> assertEquals(LoanStatus.ACTIVE, loan.getStatus()),
                    () -> assertEquals(DUE, loan.getDueDate()),
                    () -> assertEquals(0, loan.getRenewals()),
                    () -> assertNull(loan.getReturnedAt()),
                    () -> assertEquals(CopyStatus.BORROWED, loan.getCopy().getStatus()),
                    () -> assertEquals(List.of(loan), library.getActiveLoans()));
        }

        // Criterion 11
        @Test
        void timePassingMovesALoanFromNothingToReminderToOverdueNotice() {
            library.borrow(ISBN, "M1");
            clock.advanceDays(10);                                          // due in 4 days

            assertEquals(0, library.sendReminders());
            verifyNoInteractions(notifier);

            clock.advanceDays(1);                                           // due in 3 days
            assertEquals(1, library.sendReminders());
            verify(notifier).send(same(alice), eq(reminder(DUE)));

            clock.advanceDays(5);                                           // 2 days late
            assertEquals(1, library.sendReminders());
            verify(notifier).send(same(alice), eq(overdueNotice(DUE, "0.40")));
            verifyNoMoreInteractions(notifier);
        }

        // Edge case: a renewed loan is judged on its new due date only
        @Test
        void renewedLoanUsesItsNewDueDate() {
            library.borrow(ISBN, "M1");
            clock.setToday(DUE);
            library.renew(copyIdOf(effectiveJava));                         // now due DUE + 14
            LocalDate newDue = DUE.plusDays(14);

            clock.setToday(DUE.plusDays(1));                                // late for the old date only
            assertEquals(0, library.sendReminders());

            clock.setToday(newDue.minusDays(3));
            assertEquals(1, library.sendReminders());
            verify(notifier).send(same(alice), eq(reminder(newDue)));

            clock.setToday(newDue.plusDays(1));
            assertEquals(1, library.sendReminders());
            verify(notifier).send(same(alice), eq(overdueNotice(newDue, "0.20")));
            verifyNoMoreInteractions(notifier);
        }

        // Edge case: no active loan
        @Test
        void noActiveLoanSendsNothing() {
            assertEquals(0, library.sendReminders());
            verifyNoInteractions(notifier);
        }

        // Edge case: an exception from the notifier is propagated
        @Test
        void notifierExceptionIsPropagated() {
            library.borrow(ISBN, "M1");
            clock.setToday(DUE);
            doThrow(new IllegalStateException("SMTP down")).when(notifier).send(any(), any());

            IllegalStateException e = assertThrows(IllegalStateException.class, () -> library.sendReminders());

            assertEquals("SMTP down", e.getMessage());
        }
    }

    // =====================================================================
    // Progressive fine injected in the library (docs/specs/amende-progressive.md, criterion 8)
    // =====================================================================

    @Nested
    class ProgressiveFines {

        private Library progressive;

        @BeforeEach
        void setUpProgressiveLibrary() {
            progressive = new Library("Progressive", LoanPolicy.standard(), new ProgressiveFineCalculator(),
                    notifier, clock);
            progressive.addBook(TestBooks.book("isbn-0", "Effective Java", "Joshua Bloch", 2018));
            progressive.registerMember(alice);
        }

        @Test
        void giveBackTenDaysLateCreatesAFineOf290() {
            Loan loan = progressive.borrow("isbn-0", "M1");
            clock.setToday(DUE.plusDays(10));

            progressive.giveBack("isbn-0-1");

            Fine fine = loan.getFine().orElseThrow();
            assertAll(
                    () -> assertEquals(new BigDecimal("2.90"), fine.getAmount()),
                    () -> assertFalse(fine.isPaid()),
                    () -> assertEquals(new BigDecimal("2.90"), alice.unpaidFines()),
                    () -> assertEquals(LoanStatus.RETURNED, loan.getStatus()));
            verifyNoInteractions(notifier);
        }

        @Test
        void sendRemindersTenDaysLateStatesTheTieredFine() {
            Loan loan = progressive.borrow("isbn-0", "M1");
            clock.setToday(DUE.plusDays(10));
            ArgumentCaptor<String> message = ArgumentCaptor.forClass(String.class);

            assertEquals(1, progressive.sendReminders());

            verify(notifier).send(same(alice), message.capture());
            verifyNoMoreInteractions(notifier);
            assertTrue(message.getValue().contains("Amende due à ce jour : 2.90."));
            assertTrue(loan.getFine().isEmpty());
            assertEquals(0, alice.unpaidFines().compareTo(BigDecimal.ZERO));
        }

        @Test
        void giveBackOnTheDueDateCreatesNoFine() {
            Loan loan = progressive.borrow("isbn-0", "M1");
            clock.setToday(DUE);

            progressive.giveBack("isbn-0-1");

            assertTrue(loan.getFine().isEmpty());
            assertEquals(Money.ZERO, alice.unpaidFines());
        }
    }

    // =====================================================================
    // Catalogue, members, search, construction
    // =====================================================================

    @Nested
    class CatalogueAndSearch {

        @Test
        void nullCollaboratorThrows() {
            LoanPolicy policy = LoanPolicy.standard();
            FineCalculator calc = new StandardFineCalculator();
            assertThrows(IllegalArgumentException.class, () -> new Library(" ", policy, calc, notifier, clock));
            assertThrows(IllegalArgumentException.class, () -> new Library("L", null, calc, notifier, clock));
            assertThrows(IllegalArgumentException.class, () -> new Library("L", policy, null, notifier, clock));
            assertThrows(IllegalArgumentException.class, () -> new Library("L", policy, calc, null, clock));
            assertThrows(IllegalArgumentException.class, () -> new Library("L", policy, calc, notifier, null));
        }

        @Test
        void todayComesFromTheInjectedClock() {
            Clock fixed = Clock.fixed(LocalDate.of(2030, 6, 1).atStartOfDay(ZoneOffset.UTC).toInstant(), ZoneOffset.UTC);
            Library other = new Library("L", LoanPolicy.standard(), new StandardFineCalculator(), notifier, fixed);

            assertEquals(LocalDate.of(2030, 6, 1), other.today());
            assertEquals(START, library.today());
            clock.advanceDays(1);
            assertEquals(START.plusDays(1), library.today());
        }

        @Test
        void addBookAndRegisterMemberRejectNullsAndDuplicates() {
            assertThrows(IllegalArgumentException.class, () -> library.addBook(null));
            assertThrows(IllegalArgumentException.class,
                    () -> library.addBook(TestBooks.book("978-0132350884", "Copie", "X", 2008)));
            assertThrows(IllegalArgumentException.class, () -> library.registerMember(null));
            assertThrows(IllegalArgumentException.class,
                    () -> library.registerMember(new RegularMember("M1", "Alice Bis", "a2@example.com")));
            assertEquals(4, library.getBooks().size());
            assertEquals(3, library.getMembers().size());
        }

        @Test
        void findBookAndMember() {
            assertSame(cleanCode, library.findBook("978-0132350884").orElseThrow());
            assertTrue(library.findBook("000").isEmpty());
            assertSame(sam, library.findMember("M2").orElseThrow());
            assertTrue(library.findMember("M9").isEmpty());
        }

        @Test
        void returnedListsAreUnmodifiable() {
            assertThrows(UnsupportedOperationException.class, () -> library.getBooks().clear());
            assertThrows(UnsupportedOperationException.class, () -> library.getMembers().clear());
            assertThrows(UnsupportedOperationException.class, () -> library.getLoans().clear());
            assertThrows(UnsupportedOperationException.class, () -> library.getReservations().clear());
            assertThrows(UnsupportedOperationException.class, () -> library.getLibrarians().clear());
        }

        @Test
        void searchWithoutFilterReturnsWholeCatalogue() {
            assertEquals(List.of(effectiveJava, puzzlers, cleanCode, stranger), library.search(SearchCriteria.any()));
        }

        @Test
        void searchByTitleAuthorAndCategoryIgnoresCase() {
            assertEquals(List.of(effectiveJava, puzzlers), library.search(SearchCriteria.any().withTitle("JAVA")));
            assertEquals(List.of(effectiveJava, puzzlers), library.search(SearchCriteria.any().withAuthor("joshua bloch")));
            assertEquals(List.of(stranger), library.search(SearchCriteria.any().withCategory("rom")));
            assertTrue(library.search(SearchCriteria.any().withAuthor("Inconnu")).isEmpty());
        }

        @Test
        void searchOnlyAvailableAndCombinedFilters() {
            library.borrow("978-0134685991", "M1");

            assertEquals(List.of(puzzlers, cleanCode, stranger), library.search(SearchCriteria.any().onlyAvailable()));
            assertEquals(List.of(puzzlers),
                    library.search(SearchCriteria.any().withTitle("java").withAuthor("Joshua Bloch").onlyAvailable()));
        }

        @Test
        void invalidSearchCriteriaThrows() {
            assertThrows(IllegalArgumentException.class, () -> library.search(null));
            assertThrows(IllegalArgumentException.class, () -> SearchCriteria.any().withTitle(" "));
            assertThrows(IllegalArgumentException.class, () -> SearchCriteria.any().withAuthor(null));
            assertThrows(IllegalArgumentException.class, () -> SearchCriteria.any().withCategory(""));
        }

        @Test
        void policyIsTheInjectedOne() {
            LoanPolicy strict = new LoanPolicy(2, 7, 0);
            Library other = new Library("L", strict, new StandardFineCalculator(), notifier, clock);

            assertSame(strict, other.getPolicy());
            assertEquals("L", other.getName());
        }
    }

    // =====================================================================
    // Edge cases of the business rules (found with the JaCoCo report)
    // =====================================================================

    @Nested
    class BusinessRuleEdgeCases {

        @Test
        void memberWaitingForOneBookCanReserveAnotherOne() {
            library.borrow("978-0134685991", "M1");
            library.borrow("978-0132350884", "M1");
            library.reserve("978-0134685991", "M2");

            Reservation second = library.reserve("978-0132350884", "M2");

            assertTrue(second.isActive());
            assertEquals(2, library.getReservations().size());
        }

        @Test
        void returnedCopyIsNotGivenToAReservationOfAnotherBook() {
            library.borrow("978-0134685991", "M1");
            library.borrow("978-0132350884", "M1");
            Reservation samsReservation = library.reserve("978-0134685991", "M2");

            library.giveBack(copyIdOf(cleanCode));

            assertTrue(samsReservation.isActive());
            assertEquals(CopyStatus.AVAILABLE, cleanCode.getCopies().get(0).getStatus());
            assertEquals(CopyStatus.BORROWED, effectiveJava.getCopies().get(0).getStatus());
            verifyNoInteractions(notifier);
        }

        @Test
        void giveBackClosesTheActiveLoanOfTheCopyNotAnOlderClosedOne() {
            Loan alicesLoan = library.borrow("978-0134685991", "M1");
            library.giveBack(copyIdOf(effectiveJava));
            clock.advanceDays(1);
            Loan samsOtherLoan = library.borrow("978-0132350884", "M2");
            Loan samsLoan = library.borrow("978-0134685991", "M2");     // same copy as Alice's
            clock.advanceDays(1);

            Loan closed = library.giveBack(copyIdOf(effectiveJava));

            assertSame(samsLoan, closed);
            assertEquals(START, alicesLoan.getReturnedAt());
            assertEquals(START.plusDays(2), samsLoan.getReturnedAt());
            assertEquals(LoanStatus.ACTIVE, samsOtherLoan.getStatus());
            assertEquals(List.of(samsOtherLoan), library.getActiveLoans());
        }

        @Test
        void copySetAsideForOneBookDoesNotAffectBorrowingAnotherBook() {
            library.borrow("978-0134685991", "M1");
            library.reserve("978-0134685991", "M2");
            library.giveBack(copyIdOf(effectiveJava));                 // set aside for Sam

            Loan loan = library.borrow("978-0132350884", "M2");

            assertSame(cleanCode.getCopies().get(0), loan.getCopy());
            assertEquals(CopyStatus.RESERVED, effectiveJava.getCopies().get(0).getStatus());
        }

        @Test
        void copyAlreadyPickedUpIsNoLongerSetAside() {
            library.borrow("978-0134685991", "M1");
            library.reserve("978-0134685991", "M2");
            library.giveBack(copyIdOf(effectiveJava));
            Loan pickedUp = library.borrow("978-0134685991", "M2");       // takes the reserved copy
            BookCopy newCopy = librarian.addCopy(effectiveJava);

            Loan second = library.borrow("978-0134685991", "M2");

            assertSame(newCopy, second.getCopy());
            assertNotSame(pickedUp.getCopy(), second.getCopy());
            assertEquals(0, effectiveJava.availableCopies());
        }

        @Test
        void ambiguousCopyIdIsRejected() {
            effectiveJava.addCopy("DUP");
            cleanCode.addCopy("DUP");

            IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> library.giveBack("DUP"));

            assertTrue(e.getMessage().contains("Several"));
            assertThrows(IllegalArgumentException.class, () -> library.renew("DUP"));
            assertThrows(IllegalArgumentException.class, () -> librarian.removeCopy("DUP"));
        }

        @Test
        void copyThatIsNotAvailableIsNotGivenToAWaitingMember() {
            library.borrow("978-0134685991", "M1");
            Reservation samsReservation = library.reserve("978-0134685991", "M2");

            library.copyBecameAvailable(effectiveJava.getCopies().get(0));   // still BORROWED

            assertTrue(samsReservation.isActive());
            verifyNoInteractions(notifier);
        }
    }

    // =====================================================================
    // Edge cases that no other test covered (boundaries and ordering rules)
    // =====================================================================

    @Nested
    class UncoveredEdgeCases {

        @ParameterizedTest(name = "[{index}] isbn=<{0}>, member=<{1}>")
        @CsvSource(value = {
                "NULL,           M1",
                "'   ',          M1",
                "978-0134685991, NULL",
                "978-0134685991, ''"
        }, nullValues = "NULL")
        void borrowWithNullOrBlankIdsThrows(String isbn, String memberId) {
            assertThrows(IllegalArgumentException.class, () -> library.borrow(isbn, memberId));
            assertTrue(library.getLoans().isEmpty());
        }

        @ParameterizedTest(name = "[{index}] copyId=<{0}>")
        @CsvSource(value = {"NULL", "''", "'   '"}, nullValues = "NULL")
        void giveBackAndRenewWithNullOrBlankCopyIdThrow(String copyId) {
            library.borrow("978-0134685991", "M1");

            assertThrows(IllegalArgumentException.class, () -> library.giveBack(copyId));
            assertThrows(IllegalArgumentException.class, () -> library.renew(copyId));
            assertEquals(1, library.getActiveLoans().size());
        }

        @Test
        void returningABookFreesASlotUnderTheLoanLimit() {
            library.borrow("978-0134685991", "M1");
            library.borrow("978-0321336781", "M1");
            library.borrow("978-0132350884", "M1");                         // Alice: 3/3
            assertThrows(IllegalStateException.class, () -> library.borrow("978-2070360024", "M1"));

            library.giveBack(copyIdOf(cleanCode));

            assertNotNull(library.borrow("978-2070360024", "M1"));
            assertEquals(3, alice.getBorrowedBooks().size());
        }

        @Test
        void bookWithoutAnyCopyCannotBeBorrowedButCanBeReserved() {
            Book noCopy = new Book("978-0000000001", "Sans exemplaire", 2020,
                    new Author("A0", "Anonyme", 1950), TestBooks.CATEGORY);
            library.addBook(noCopy);

            assertThrows(IllegalStateException.class, () -> library.borrow("978-0000000001", "M1"));
            assertTrue(library.reserve("978-0000000001", "M1").isActive());
        }

        @Test
        void bookWhoseOnlyCopyIsLostCannotBeBorrowed() {
            effectiveJava.getCopies().get(0).markLost();

            assertThrows(IllegalStateException.class, () -> library.borrow("978-0134685991", "M1"));
            assertEquals(0, effectiveJava.availableCopies());
        }

        @Test
        void copySetAsideIsUsedFirstEvenWhenAnotherCopyIsAvailable() {
            BookCopy first = effectiveJava.getCopies().get(0);
            BookCopy second = librarian.addCopy(effectiveJava);
            library.borrow("978-0134685991", "M1");                         // first
            library.borrow("978-0134685991", "M3");                         // second
            library.reserve("978-0134685991", "M2");
            library.giveBack(first.getCopyId());                            // set aside for Sam
            library.giveBack(second.getCopyId());                           // nobody waiting: available

            Loan samsLoan = library.borrow("978-0134685991", "M2");

            assertSame(first, samsLoan.getCopy());
            assertEquals(CopyStatus.AVAILABLE, second.getStatus());
        }

        @Test
        void anotherMemberGetsTheFreeCopyAndNotTheOneSetAside() {
            BookCopy first = effectiveJava.getCopies().get(0);
            BookCopy second = librarian.addCopy(effectiveJava);
            library.borrow("978-0134685991", "M1");
            library.borrow("978-0134685991", "M3");
            library.reserve("978-0134685991", "M2");
            library.giveBack(first.getCopyId());
            library.giveBack(second.getCopyId());

            Loan paulsLoan = library.borrow("978-0134685991", "M3");

            assertSame(second, paulsLoan.getCopy());
            assertEquals(CopyStatus.RESERVED, first.getStatus());
        }

        @Test
        void copySetAsideStaysReservedWhileTheMemberIsAtTheLoanLimit() {
            library.borrow("978-0134685991", "M2");                         // Sam holds Effective Java
            library.borrow("978-0321336781", "M1");
            library.borrow("978-0132350884", "M1");
            library.borrow("978-2070360024", "M1");                         // Alice: 3/3
            library.reserve("978-0134685991", "M1");
            library.giveBack(copyIdOf(effectiveJava));                      // set aside for Alice

            assertThrows(IllegalStateException.class, () -> library.borrow("978-0134685991", "M1"));
            assertEquals(CopyStatus.RESERVED, effectiveJava.getCopies().get(0).getStatus());
            assertThrows(IllegalStateException.class, () -> library.borrow("978-0134685991", "M3"));

            library.giveBack(copyIdOf(stranger));
            Loan loan = library.borrow("978-0134685991", "M1");

            assertSame(effectiveJava.getCopies().get(0), loan.getCopy());
        }

        @Test
        void eachReturnedCopyServesTheNextWaitingReservation() {
            Member zoe = new RegularMember("M4", "Zoé", "zoe@example.com");
            library.registerMember(zoe);
            BookCopy first = effectiveJava.getCopies().get(0);
            BookCopy second = librarian.addCopy(effectiveJava);
            library.borrow("978-0134685991", "M1");
            library.borrow("978-0134685991", "M3");
            Reservation samsReservation = library.reserve("978-0134685991", "M2");
            Reservation zoesReservation = library.reserve("978-0134685991", "M4");

            library.giveBack(first.getCopyId());
            library.giveBack(second.getCopyId());

            assertSame(first, samsReservation.getFulfilledBy().orElseThrow());
            assertSame(second, zoesReservation.getFulfilledBy().orElseThrow());
            verify(notifier).send(same(sam), contains(first.getCopyId()));
            verify(notifier).send(same(zoe), contains(second.getCopyId()));
            verifyNoMoreInteractions(notifier);
        }

        @Test
        void renewOnTheDueDateItselfIsAllowed() {
            library.borrow("978-0134685991", "M1");
            clock.setToday(DUE);

            Loan loan = library.renew(copyIdOf(effectiveJava));

            assertEquals(DUE.plusDays(14), loan.getDueDate());
        }

        @Test
        void renewIsRefusedWhenThePolicyAllowsNoRenewal() {
            Library noRenewal = new Library("Annexe", new LoanPolicy(10, 14, 0), new StandardFineCalculator(), notifier, clock);
            noRenewal.addBook(TestBooks.book("isbn-0", "Title", "Author", 2000));
            noRenewal.registerMember(alice);
            Loan loan = noRenewal.borrow("isbn-0", "M1");

            assertThrows(IllegalStateException.class, () -> noRenewal.renew("isbn-0-1"));
            assertEquals(0, loan.getRenewals());
            assertEquals(DUE, loan.getDueDate());
        }

        @Test
        void sendRemindersCountsEveryOverdueOrSoonDueLoan() {
            library.borrow("978-0134685991", "M1");                         // due day 14
            clock.advanceDays(3);
            library.borrow("978-0132350884", "M2");                         // due day 17
            library.borrow("978-0321336781", "M3");
            library.renew(copyIdOf(puzzlers));                              // due day 31
            clock.setToday(DUE.plusDays(1));                                // day 15

            assertEquals(2, library.sendReminders());

            verify(notifier).send(same(alice), startsWith("Retard"));
            verify(notifier).send(same(sam), startsWith("Rappel"));
            verify(notifier, never()).send(same(paul), any());
        }

        @Test
        void renewedLoanIsNotRemindedUntilItsNewDueDateApproaches() {
            library.borrow("978-0134685991", "M1");
            clock.advanceDays(12);                                          // reminder would be due
            library.renew(copyIdOf(effectiveJava));                         // now due day 28

            assertEquals(0, library.sendReminders());
            verifyNoInteractions(notifier);
        }

        @Test
        void todayUsesTheTimeZoneOfTheClock() {
            Instant lateEvening = Instant.parse("2026-01-04T23:30:00Z");    // already Jan 5 in Paris
            Clock paris = Clock.fixed(lateEvening, ZoneId.of("Europe/Paris"));
            Clock utc = Clock.fixed(lateEvening, ZoneOffset.UTC);
            FineCalculator calc = new StandardFineCalculator();

            assertEquals(START, new Library("P", LoanPolicy.standard(), calc, notifier, paris).today());
            assertEquals(START.minusDays(1), new Library("U", LoanPolicy.standard(), calc, notifier, utc).today());
        }

        @Test
        void authorFilterIsAWholeNameAndCategoryFilterAWholeCode() {
            assertTrue(library.search(SearchCriteria.any().withAuthor("Bloch")).isEmpty());
            assertTrue(library.search(SearchCriteria.any().withCategory("INF")).isEmpty());
            assertEquals(List.of(effectiveJava, puzzlers, cleanCode), library.search(SearchCriteria.any().withCategory("info")));
        }

        @Test
        void titleFilterMatchesAnySubstring() {
            assertEquals(List.of(effectiveJava), library.search(SearchCriteria.any().withTitle("FFECTIVE j")));
            assertEquals(List.of(stranger), library.search(SearchCriteria.any().withTitle("l'étranger")));
        }

        @Test
        void bookIsFoundByAnyOfItsAuthors() {
            stranger.addAuthor(new Author("A10", "Neal Gafter", 1968));

            assertEquals(List.of(stranger), library.search(SearchCriteria.any().withAuthor("NEAL GAFTER")));
            assertEquals(List.of(stranger), library.search(SearchCriteria.any().withAuthor("albert camus")));
        }

        @Test
        void bookWhoseOnlyCopyIsSetAsideIsNotAvailableInSearch() {
            library.borrow("978-0134685991", "M1");
            library.reserve("978-0134685991", "M2");
            library.giveBack(copyIdOf(effectiveJava));

            assertFalse(library.search(SearchCriteria.any().onlyAvailable()).contains(effectiveJava));
        }

        @Test
        void searchCriteriaAreImmutableAndTheLastValueWins() {
            SearchCriteria base = SearchCriteria.any();
            SearchCriteria java = base.withTitle("java");
            SearchCriteria clean = java.withTitle("clean");
            SearchCriteria available = base.onlyAvailable();

            assertNull(base.titleContains());
            assertFalse(base.availableOnly());
            assertTrue(available.availableOnly());
            assertEquals("java", java.titleContains());
            assertEquals(List.of(cleanCode), library.search(clean));
        }

        @Test
        void searchResultAndActiveLoansAreUnmodifiable() {
            library.borrow("978-0134685991", "M1");

            assertThrows(UnsupportedOperationException.class, () -> library.search(SearchCriteria.any()).clear());
            assertThrows(UnsupportedOperationException.class, () -> library.getActiveLoans().clear());
        }
    }
}
