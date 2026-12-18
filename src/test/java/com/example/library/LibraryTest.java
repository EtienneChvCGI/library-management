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
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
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

    // ---- fixtures of the reservation queue / pickup deadline feature ----

    private static final String EJ = "978-0134685991";
    private static final LocalDateTime READY_AT = START.atStartOfDay();                    // 2026-01-05T00:00
    private static final LocalDateTime PICKUP_DEADLINE = LocalDateTime.of(2026, 1, 8, 0, 0); // READY_AT + 72 h

    /** Alice borrows Effective Java, Sam reserves it, Alice returns it now: Sam's reservation is READY. */
    private Reservation samsReadyReservation() {
        library.borrow(EJ, "M1");
        Reservation reservation = library.reserve(EJ, "M2");
        library.giveBack(copyIdOf(effectiveJava));
        return reservation;
    }

    /** Adds a book {@code isbn-<i>} with one copy, borrowed by Paul so that it can be reserved. */
    private Book extraBookHeldByPaul(int i) {
        Book book = TestBooks.book("isbn-" + i, "Title " + i, "Author", 2000);
        library.addBook(book);
        library.borrow("isbn-" + i, "M3");
        return book;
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
                "11, 0",   // due in 3 days
                "12, 1",   // due in 2 days
                "14, 1"    // due today
        })
        void reminderIsSentFromTwoDaysBeforeTheDueDate(int days, int expected) {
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

    // =====================================================================
    // Reservation queue: READY status, 72 h pickup deadline, expiration
    // (docs/specs/reservation-file-attente.md)
    // =====================================================================

    @Nested
    class PickupDeadline {

        @Test
        void nowComesFromTheInjectedClockInItsZone() {                              // CA17
            assertEquals(READY_AT, library.now());
            clock.advanceHours(5);
            assertEquals(LocalDateTime.of(2026, 1, 5, 5, 0), library.now());
            clock.setNow(LocalDateTime.of(2026, 1, 7, 23, 59));
            assertEquals(LocalDateTime.of(2026, 1, 7, 23, 59), library.now());
            assertEquals(LocalDate.of(2026, 1, 7), library.today());

            Instant lateEvening = Instant.parse("2026-01-04T23:30:00Z");
            Library paris = new Library("P", LoanPolicy.standard(), new StandardFineCalculator(), notifier,
                    Clock.fixed(lateEvening, ZoneId.of("Europe/Paris")));
            assertEquals(LocalDateTime.of(2026, 1, 5, 0, 30), paris.now());
        }

        @Test
        void giveBackMakesTheOldestWaitingReservationReadyAsOfNow() {              // CA5, R6, R10
            clock.setNow(LocalDateTime.of(2026, 1, 5, 10, 30));

            Reservation reservation = samsReadyReservation();

            assertAll(
                    () -> assertEquals(ReservationStatus.READY, reservation.getStatus()),
                    () -> assertEquals(library.now(), reservation.getReadyAt().orElseThrow()),
                    () -> assertEquals(LocalDateTime.of(2026, 1, 8, 10, 30), reservation.getPickupDeadline().orElseThrow()),
                    () -> assertEquals(CopyStatus.RESERVED, effectiveJava.getCopies().get(0).getStatus()));
            verify(notifier).send(same(sam), contains("2026-01-08T10:30"));
            verifyNoMoreInteractions(notifier);
        }

        @Test
        void librarianAddingACopyMakesTheWaitingReservationReadyAsOfNow() {        // R5, R6
            library.borrow(EJ, "M1");
            Reservation reservation = library.reserve(EJ, "M2");
            clock.setNow(LocalDateTime.of(2026, 1, 6, 9, 15));

            BookCopy added = librarian.addCopy(effectiveJava);

            assertSame(added, reservation.getFulfilledBy().orElseThrow());
            assertEquals(LocalDateTime.of(2026, 1, 6, 9, 15), reservation.getReadyAt().orElseThrow());
            assertEquals(LocalDateTime.of(2026, 1, 9, 9, 15), reservation.getPickupDeadline().orElseThrow());
        }

        @Test
        void borrowByTheMemberCollectsTheReadyReservation() {                       // CA6, R7
            Reservation reservation = samsReadyReservation();

            Loan loan = library.borrow(EJ, "M2");

            assertSame(effectiveJava.getCopies().get(0), loan.getCopy());
            assertEquals(CopyStatus.BORROWED, loan.getCopy().getStatus());
            assertEquals(ReservationStatus.COLLECTED, reservation.getStatus());
            assertEquals(List.of(effectiveJava), sam.getBorrowedBooks());
        }

        @ParameterizedTest(name = "[{index}] Sam borrows at {0} -> reservation {1}")
        @CsvSource({
                "2026-01-07T23:59, COLLECTED",
                "2026-01-08T00:00, COLLECTED",     // C1: exactly at the deadline
                "2026-01-08T00:01, EXPIRED"        // C2: one minute after
        })
        void collectingIsAllowedUntilTheDeadlineIncluded(LocalDateTime moment, ReservationStatus expected) {  // CA10, C1, C2
            Reservation reservation = samsReadyReservation();
            clock.setNow(moment);

            Loan loan = library.borrow(EJ, "M2");

            assertSame(effectiveJava.getCopies().get(0), loan.getCopy());
            assertSame(sam, loan.getMember());
            assertEquals(expected, reservation.getStatus());
            int messages = expected == ReservationStatus.EXPIRED ? 2 : 1;          // + expiration notice (C2)
            verify(notifier, times(messages)).send(same(sam), contains("Effective Java"));
            verifyNoMoreInteractions(notifier);
        }

        @ParameterizedTest(name = "[{index}] {0} day(s) later -> {1}")
        @CsvSource({
                "2, COLLECTED",
                "3, COLLECTED",                    // 2026-01-08T00:00 = deadline
                "4, EXPIRED"
        })
        void withWholeDaysOnlyTheThirdDayIsStillInTime(int days, ReservationStatus expected) {  // C19
            Reservation reservation = samsReadyReservation();
            clock.advanceDays(days);

            library.borrow(EJ, "M2");

            assertEquals(expected, reservation.getStatus());
        }

        @Test
        void expiredCopyGoesToTheNextWaitingMemberAndTheLateMemberCannotBorrowIt() {  // C3, CA12, CA13
            library.borrow(EJ, "M1");
            Reservation samsReservation = library.reserve(EJ, "M2");
            Reservation paulsReservation = library.reserve(EJ, "M3");
            library.giveBack(copyIdOf(effectiveJava));
            LocalDateTime detection = PICKUP_DEADLINE.plusMinutes(1);
            clock.setNow(detection);

            assertThrows(IllegalStateException.class, () -> library.borrow(EJ, "M2"));

            BookCopy copy = effectiveJava.getCopies().get(0);
            assertAll(
                    () -> assertEquals(ReservationStatus.EXPIRED, samsReservation.getStatus()),
                    () -> assertEquals(ReservationStatus.READY, paulsReservation.getStatus()),
                    () -> assertSame(copy, paulsReservation.getFulfilledBy().orElseThrow()),
                    () -> assertEquals(detection, paulsReservation.getReadyAt().orElseThrow()),
                    () -> assertEquals(detection.plusHours(72), paulsReservation.getPickupDeadline().orElseThrow()),
                    () -> assertEquals(CopyStatus.RESERVED, copy.getStatus()),
                    () -> assertTrue(sam.getBorrowedBooks().isEmpty()));
            verify(notifier, times(2)).send(same(sam), contains("Effective Java"));   // ready, then expired
            verify(notifier, times(1)).send(same(paul), contains("Effective Java"));
            verifyNoMoreInteractions(notifier);
        }

        @ParameterizedTest(name = "[{index}] expireReservations at {0} -> 0")
        @ValueSource(strings = {"2026-01-05T00:00", "2026-01-07T23:59", "2026-01-08T00:00"})
        void nothingExpiresUntilTheDeadlineHasPassed(LocalDateTime moment) {        // C4, CA11
            Reservation reservation = samsReadyReservation();
            clearInvocations(notifier);
            clock.setNow(moment);

            assertEquals(0, library.expireReservations());

            assertEquals(ReservationStatus.READY, reservation.getStatus());
            assertEquals(CopyStatus.RESERVED, effectiveJava.getCopies().get(0).getStatus());
            verifyNoInteractions(notifier);
        }

        @Test
        void lateDetectionGivesTheNextMemberAFull72HoursFromDetection() {          // C5, CA12, R9 (i)
            library.borrow(EJ, "M1");
            library.reserve(EJ, "M2");
            Reservation paulsReservation = library.reserve(EJ, "M3");
            library.giveBack(copyIdOf(effectiveJava));
            clock.setNow(LocalDateTime.of(2026, 1, 10, 0, 0));

            assertEquals(1, library.expireReservations());

            assertEquals(LocalDateTime.of(2026, 1, 10, 0, 0), paulsReservation.getReadyAt().orElseThrow());
            assertEquals(LocalDateTime.of(2026, 1, 13, 0, 0), paulsReservation.getPickupDeadline().orElseThrow());
        }

        @Test
        void expiringTwiceCountsAndNotifiesOnlyOnce() {                             // C6, CA11
            Reservation reservation = samsReadyReservation();
            clearInvocations(notifier);
            clock.setNow(PICKUP_DEADLINE.plusMinutes(1));

            assertEquals(1, library.expireReservations());
            assertEquals(0, library.expireReservations());

            assertEquals(ReservationStatus.EXPIRED, reservation.getStatus());
            verify(notifier, times(1)).send(same(sam), contains("Effective Java"));
            verifyNoMoreInteractions(notifier);
        }

        @Test
        void withNobodyWaitingTheExpiredCopyBecomesAvailable() {                    // CA12
            samsReadyReservation();
            clock.setNow(PICKUP_DEADLINE.plusMinutes(1));

            library.expireReservations();

            assertEquals(CopyStatus.AVAILABLE, effectiveJava.getCopies().get(0).getStatus());
            assertSame(paul, library.borrow(EJ, "M3").getMember());
        }

        @Test
        void aStaleReadyReservationStaysReadyUntilSomethingProcessesIt() {          // 0.5: no scheduler
            Reservation reservation = samsReadyReservation();
            clock.setNow(PICKUP_DEADLINE.plusDays(10));

            assertEquals(ReservationStatus.READY, reservation.getStatus());
            assertTrue(reservation.isExpiredAt(library.now()));
        }

        @ParameterizedTest(name = "[{index}] {0} processes expirations first")
        @ValueSource(strings = {"borrow", "reserve", "giveBack", "renew"})
        void facadeOperationsProcessExpirationsFirst(String operation) {            // CA13, R11
            library.borrow("978-0132350884", "M1");                                 // Alice also holds Clean Code
            Reservation reservation = samsReadyReservation();
            clearInvocations(notifier);
            clock.setNow(PICKUP_DEADLINE.plusMinutes(1));

            switch (operation) {
                case "borrow" -> library.borrow("978-0321336781", "M3");
                case "reserve" -> library.reserve("978-0132350884", "M3");
                case "giveBack" -> library.giveBack(copyIdOf(cleanCode));
                case "renew" -> library.renew(copyIdOf(cleanCode));
                default -> fail(operation);
            }

            assertEquals(ReservationStatus.EXPIRED, reservation.getStatus());
            assertEquals(CopyStatus.AVAILABLE, effectiveJava.getCopies().get(0).getStatus());
            verify(notifier).send(same(sam), contains("Effective Java"));
        }

        @ParameterizedTest(name = "[{index}] {0}: IAE without expiring")
        @ValueSource(strings = {"borrow-isbn", "borrow-member", "reserve-isbn", "reserve-member", "giveBack", "renew"})
        void invalidArgumentsThrowBeforeAnyExpiration(String operation) {           // CA13, R11
            Reservation reservation = samsReadyReservation();
            clearInvocations(notifier);
            clock.setNow(PICKUP_DEADLINE.plusDays(1));

            assertThrows(IllegalArgumentException.class, () -> {
                switch (operation) {
                    case "borrow-isbn" -> library.borrow("000-0000000000", "M3");
                    case "borrow-member" -> library.borrow(EJ, "M9");
                    case "reserve-isbn" -> library.reserve("000-0000000000", "M3");
                    case "reserve-member" -> library.reserve(EJ, "M9");
                    case "giveBack" -> library.giveBack("no-such-copy");
                    case "renew" -> library.renew("no-such-copy");
                    default -> fail(operation);
                }
            });

            assertEquals(ReservationStatus.READY, reservation.getStatus());
            assertEquals(CopyStatus.RESERVED, effectiveJava.getCopies().get(0).getStatus());
            verifyNoInteractions(notifier);
        }

        @Test
        void giveBackServesTheQueueWithTheExpiredCopyBeforeTheReturnedOne() {      // CA13, R11 ordering
            BookCopy first = effectiveJava.getCopies().get(0);
            BookCopy second = librarian.addCopy(effectiveJava);
            library.borrow(EJ, "M1");                                               // first
            library.borrow(EJ, "M1");                                               // second
            Reservation samsReservation = library.reserve(EJ, "M2");
            Reservation paulsReservation = library.reserve(EJ, "M3");
            library.giveBack(first.getCopyId());                                    // set aside for Sam
            clock.setNow(PICKUP_DEADLINE.plusMinutes(1));

            library.giveBack(second.getCopyId());

            assertEquals(ReservationStatus.EXPIRED, samsReservation.getStatus());
            assertSame(first, paulsReservation.getFulfilledBy().orElseThrow());
            assertEquals(CopyStatus.AVAILABLE, second.getStatus());
        }

        @Test
        void expiredReservationsAreProcessedInCreationOrder() {                    // R9
            RecordingNotifier recording = new RecordingNotifier();
            Library other = new Library("Annexe", LoanPolicy.standard(), new StandardFineCalculator(), recording, clock);
            Book first = TestBooks.book("isbn-a", "Premier", "Author", 2000);
            Book second = TestBooks.book("isbn-b", "Second", "Author", 2000);
            other.addBook(first);
            other.addBook(second);
            List.of(alice, sam, paul).forEach(other::registerMember);
            other.borrow("isbn-a", "M1");
            other.borrow("isbn-b", "M1");
            Reservation samsReservation = other.reserve("isbn-a", "M2");
            Reservation paulsReservation = other.reserve("isbn-b", "M3");
            other.giveBack("isbn-b-1");                                             // Paul READY first
            other.giveBack("isbn-a-1");                                             // then Sam
            recording.sent.clear();
            clock.setNow(PICKUP_DEADLINE.plusMinutes(1));

            assertEquals(2, other.expireReservations());

            assertEquals(ReservationStatus.EXPIRED, samsReservation.getStatus());
            assertEquals(ReservationStatus.EXPIRED, paulsReservation.getStatus());
            assertEquals(List.of(sam, paul), recording.sent.stream().map(RecordingNotifier.Sent::member).toList());
        }

        @Test
        void expiringAReservationWhoseCopyWasLostLeavesTheCopyLost() {             // C13, CA14
            library.borrow(EJ, "M1");
            Reservation samsReservation = library.reserve(EJ, "M2");
            Reservation paulsReservation = library.reserve(EJ, "M3");
            library.giveBack(copyIdOf(effectiveJava));
            BookCopy copy = effectiveJava.getCopies().get(0);
            copy.markLost();
            clock.setNow(PICKUP_DEADLINE.plusMinutes(1));

            assertEquals(1, library.expireReservations());

            assertEquals(ReservationStatus.EXPIRED, samsReservation.getStatus());
            assertEquals(CopyStatus.LOST, copy.getStatus());
            assertEquals(ReservationStatus.WAITING, paulsReservation.getStatus());
            verify(notifier, never()).send(same(paul), any());
        }

        @Test
        void readyReservationWhoseCopyWasLostGivesNoCopy() {                        // R7
            Reservation reservation = samsReadyReservation();
            effectiveJava.getCopies().get(0).markLost();

            assertThrows(IllegalStateException.class, () -> library.borrow(EJ, "M2"));
            assertEquals(ReservationStatus.READY, reservation.getStatus());
        }

        @Test
        void copyStillHeldByAnotherReadyReservationIsNotReleased() {               // R9.3, defensive branch
            library.borrow(EJ, "M1");
            Reservation samsReservation = library.reserve(EJ, "M2");
            Reservation paulsReservation = library.reserve(EJ, "M3");
            library.giveBack(copyIdOf(effectiveJava));                              // READY for Sam until 01-08
            BookCopy copy = effectiveJava.getCopies().get(0);
            copy.releaseReservation();                                              // bypasses the facade
            clock.setNow(LocalDateTime.of(2026, 1, 6, 0, 0));
            library.copyBecameAvailable(copy);                                      // READY for Paul until 01-09
            clock.setNow(PICKUP_DEADLINE.plusMinutes(1));

            assertEquals(1, library.expireReservations());

            assertEquals(ReservationStatus.EXPIRED, samsReservation.getStatus());
            assertEquals(ReservationStatus.READY, paulsReservation.getStatus());
            assertEquals(CopyStatus.RESERVED, copy.getStatus());
            assertSame(copy, library.borrow(EJ, "M3").getCopy());
        }
    }

    @Nested
    class ReservationLimit {

        @Test
        void limitIsThree() {
            assertEquals(3, Library.MAX_ACTIVE_RESERVATIONS);
        }

        @ParameterizedTest(name = "[{index}] {0} waiting reservation(s) -> new one accepted={1}")
        @CsvSource({"0, true", "1, true", "2, true", "3, false"})
        void limitOfThreeActiveReservations(int existing, boolean accepted) {       // R4, CA8
            for (int i = 0; i < existing; i++) {
                extraBookHeldByPaul(i);
                library.reserve("isbn-" + i, "M2");
            }
            extraBookHeldByPaul(existing);

            if (accepted) {
                assertEquals(ReservationStatus.WAITING, library.reserve("isbn-" + existing, "M2").getStatus());
            } else {
                IllegalStateException e = assertThrows(IllegalStateException.class,
                        () -> library.reserve("isbn-" + existing, "M2"));
                assertTrue(e.getMessage().contains("limit"), e.getMessage());
            }
            assertEquals(accepted ? existing + 1 : existing, library.getReservations().size());
        }

        @ParameterizedTest(name = "[{index}] {0} READY + {1} WAITING: 4th refused")
        @CsvSource({"0, 3", "1, 2", "3, 0"})
        void readyReservationsCountTowardsTheLimit(int ready, int waiting) {        // C7, C8, CA8
            for (int i = 0; i < 3; i++) {
                extraBookHeldByPaul(i);
                library.reserve("isbn-" + i, "M2");
            }
            for (int i = 0; i < ready; i++) {
                library.giveBack("isbn-" + i + "-1");                               // set aside for Sam
            }
            extraBookHeldByPaul(3);
            clearInvocations(notifier);

            assertThrows(IllegalStateException.class, () -> library.reserve("isbn-3", "M2"));

            assertEquals(3, library.getReservations().size());
            assertEquals(ready, library.getReservations().stream()
                    .filter(r -> r.getStatus() == ReservationStatus.READY).count());
            verifyNoInteractions(notifier);
            assertEquals("R4", library.reserve("isbn-3", "M1").getId());           // no number consumed
        }

        @Test
        void collectedCancelledAndExpiredReservationsDoNotCount() {                 // C9, CA9
            extraBookHeldByPaul(0);
            Reservation collected = library.reserve("isbn-0", "M2");
            library.giveBack("isbn-0-1");
            library.borrow("isbn-0", "M2");
            extraBookHeldByPaul(1);
            Reservation cancelled = library.reserve("isbn-1", "M2");
            cancelled.cancel();
            extraBookHeldByPaul(2);
            Reservation expired = library.reserve("isbn-2", "M2");
            library.giveBack("isbn-2-1");
            clock.advanceHours(73);
            assertEquals(1, library.expireReservations());
            extraBookHeldByPaul(3);
            extraBookHeldByPaul(4);
            extraBookHeldByPaul(5);
            extraBookHeldByPaul(6);
            library.reserve("isbn-3", "M2");
            library.reserve("isbn-4", "M2");

            Reservation third = library.reserve("isbn-5", "M2");

            assertEquals(ReservationStatus.COLLECTED, collected.getStatus());
            assertEquals(ReservationStatus.CANCELLED, cancelled.getStatus());
            assertEquals(ReservationStatus.EXPIRED, expired.getStatus());
            assertEquals(ReservationStatus.WAITING, third.getStatus());
            assertThrows(IllegalStateException.class, () -> library.reserve("isbn-6", "M2"));
        }

        @Test
        void cancellingFreesASlot() {                                               // C10, CA9
            List<Reservation> three = new java.util.ArrayList<>();
            for (int i = 0; i < 4; i++) {
                extraBookHeldByPaul(i);
            }
            for (int i = 0; i < 3; i++) {
                three.add(library.reserve("isbn-" + i, "M2"));
            }
            assertThrows(IllegalStateException.class, () -> library.reserve("isbn-3", "M2"));

            three.get(1).cancel();

            assertEquals(ReservationStatus.WAITING, library.reserve("isbn-3", "M2").getStatus());
        }

        @ParameterizedTest(name = "[{index}] reserve at {0} -> accepted={1}")
        @CsvSource({
                "2026-01-08T00:00, false",         // READY still counts at the deadline
                "2026-01-08T00:01, true"           // C11: expires at the start of reserve
        })
        void reservationExpiringAtTheStartOfReserveFreesASlot(LocalDateTime moment, boolean accepted) {  // C11, CA13
            extraBookHeldByPaul(0);
            Reservation ready = library.reserve("isbn-0", "M2");
            library.giveBack("isbn-0-1");                                           // READY until 01-08T00:00
            for (int i = 1; i <= 3; i++) {
                extraBookHeldByPaul(i);
            }
            library.reserve("isbn-1", "M2");
            library.reserve("isbn-2", "M2");
            clock.setNow(moment);

            if (accepted) {
                assertEquals(ReservationStatus.WAITING, library.reserve("isbn-3", "M2").getStatus());
                assertEquals(ReservationStatus.EXPIRED, ready.getStatus());
            } else {
                assertThrows(IllegalStateException.class, () -> library.reserve("isbn-3", "M2"));
                assertEquals(ReservationStatus.READY, ready.getStatus());
            }
        }

        @Test
        void existingRefusalsAreCheckedBeforeTheLimit() {                           // R4: limit after R3
            for (int i = 0; i < 3; i++) {
                extraBookHeldByPaul(i);
                library.reserve("isbn-" + i, "M2");
            }
            library.borrow("978-0132350884", "M2");                                 // Sam holds Clean Code

            assertTrue(assertThrows(IllegalStateException.class, () -> library.reserve(EJ, "M2"))
                    .getMessage().contains("borrow"));
            assertTrue(assertThrows(IllegalStateException.class, () -> library.reserve("isbn-0", "M2"))
                    .getMessage().contains("already reserved"));
            assertTrue(assertThrows(IllegalStateException.class, () -> library.reserve("978-0132350884", "M2"))
                    .getMessage().contains("holds"));
        }

        @ParameterizedTest(name = "[{index}] {0}: same limit of 3")
        @EnumSource(MembershipType.class)
        void theLimitIsTheSameForEveryMembershipType(MembershipType type) {        // 0.3
            Member member = TestMembers.create(type);
            library.registerMember(member);
            for (int i = 0; i < 4; i++) {
                extraBookHeldByPaul(i);
            }
            for (int i = 0; i < 3; i++) {
                library.reserve("isbn-" + i, member.getId());
            }

            assertThrows(IllegalStateException.class, () -> library.reserve("isbn-3", member.getId()));
        }
    }

    @Nested
    class ReservationQueueRegressions {

        @Test
        void collectedReservationGivesNoRightToTheCopySetAsideForSomeoneElse() {   // C12, CA7 (bug 0.6)
            Reservation samsReservation = samsReadyReservation();
            library.borrow(EJ, "M2");                                               // Sam collects
            Reservation paulsReservation = library.reserve(EJ, "M3");
            library.giveBack(copyIdOf(effectiveJava));                              // set aside for Paul
            BookCopy copy = effectiveJava.getCopies().get(0);

            assertThrows(IllegalStateException.class, () -> library.borrow(EJ, "M2"));

            assertEquals(ReservationStatus.COLLECTED, samsReservation.getStatus());
            assertEquals(CopyStatus.RESERVED, copy.getStatus());
            assertEquals(ReservationStatus.READY, paulsReservation.getStatus());
            assertSame(copy, paulsReservation.getFulfilledBy().orElseThrow());

            Reservation again = library.reserve(EJ, "M2");

            assertEquals(ReservationStatus.WAITING, again.getStatus());
            assertSame(copy, library.borrow(EJ, "M3").getCopy());
        }

        @Test
        void bookWhoseCopiesAreAllLostCanBeReserved() {                             // C14, CA16
            effectiveJava.getCopies().get(0).markLost();

            assertEquals(ReservationStatus.WAITING, library.reserve(EJ, "M2").getStatus());
        }

        @Test
        void readyReservationDoesNotBlockRenewal() {                                // C16, CA15, R12
            BookCopy second = librarian.addCopy(effectiveJava);
            Loan alicesLoan = library.borrow(EJ, "M1");
            library.borrow(EJ, "M3");
            Reservation reservation = library.reserve(EJ, "M2");
            library.giveBack(second.getCopyId());                                   // READY for Sam

            library.renew(alicesLoan.getCopy().getCopyId());

            assertEquals(ReservationStatus.READY, reservation.getStatus());
            assertEquals(DUE.plusDays(14), alicesLoan.getDueDate());
        }

        @Test
        void waitingReservationStillBlocksRenewalNextToAReadyOne() {               // CA15
            Member zoe = new RegularMember("M4", "Zoé", "zoe@example.com");
            library.registerMember(zoe);
            BookCopy second = librarian.addCopy(effectiveJava);
            Loan alicesLoan = library.borrow(EJ, "M1");
            library.borrow(EJ, "M3");
            library.reserve(EJ, "M2");
            library.reserve(EJ, "M4");
            library.giveBack(second.getCopyId());                                   // Sam READY, Zoé WAITING

            assertThrows(IllegalStateException.class, () -> library.renew(alicesLoan.getCopy().getCopyId()));
            assertEquals(0, alicesLoan.getRenewals());
        }
    }

    // =====================================================================
    // Cancelling a reservation (docs/specs/annulation-reservation.md)
    // =====================================================================

    /** Moment of the cancellation in K3: between readyAt (01-05T00:00) and the deadline (01-08T00:00). */
    private static final LocalDateTime CANCEL_AT = LocalDateTime.of(2026, 1, 6, 12, 0);

    /** Alice borrows Effective Java (its only copy C), then Sam reserves it (R1) and Paul reserves it (R2). */
    private List<Reservation> samThenPaulWaiting() {
        library.borrow(EJ, "M1");
        return List.of(library.reserve(EJ, "M2"), library.reserve(EJ, "M3"));
    }

    /** {@link #samThenPaulWaiting()}, then Alice returns C now: R1 READY until 2026-01-08T00:00, R2 WAITING. */
    private List<Reservation> samReadyPaulWaiting() {
        List<Reservation> queue = samThenPaulWaiting();
        library.giveBack(copyIdOf(effectiveJava));
        return queue;
    }

    @Nested
    class CancelReservation {

        @Test
        void cancellingAWaitingReservationReturnsItCancelledAndTouchesNoCopy() {   // CA1, CA10, R5, R7, R8, K1
            List<Reservation> queue = samThenPaulWaiting();
            BookCopy copy = effectiveJava.getCopies().get(0);

            Reservation cancelled = library.cancelReservation("R1", "M2");

            assertAll(
                    () -> assertSame(queue.get(0), cancelled),
                    () -> assertEquals(ReservationStatus.CANCELLED, cancelled.getStatus()),
                    () -> assertFalse(cancelled.isActive()),
                    () -> assertFalse(cancelled.isFulfilled()),
                    () -> assertTrue(cancelled.getReadyAt().isEmpty()),
                    () -> assertTrue(cancelled.getPickupDeadline().isEmpty()),
                    () -> assertEquals(ReservationStatus.WAITING, queue.get(1).getStatus()),
                    () -> assertEquals(CopyStatus.BORROWED, copy.getStatus()));
            verifyNoInteractions(notifier);
        }

        @Test
        void aCancelledWaitingReservationIsSkippedWhenTheCopyComesBack() {         // CA2, K2
            List<Reservation> queue = samThenPaulWaiting();
            library.cancelReservation("R1", "M2");

            library.giveBack(copyIdOf(effectiveJava));

            assertEquals(ReservationStatus.CANCELLED, queue.get(0).getStatus());
            assertEquals(ReservationStatus.READY, queue.get(1).getStatus());
            assertSame(effectiveJava.getCopies().get(0), queue.get(1).getFulfilledBy().orElseThrow());
            verify(notifier).send(same(paul), contains("Effective Java"));
            verifyNoMoreInteractions(notifier);
        }

        @Test
        void cancellingAReadyReservationGivesTheCopyToTheNextWaitingMemberAsOfNow() {  // CA3, CA5, CA10, R6, R7, R8, R12, K3
            List<Reservation> queue = samReadyPaulWaiting();
            Reservation samsReservation = queue.get(0);
            Reservation paulsReservation = queue.get(1);
            BookCopy copy = effectiveJava.getCopies().get(0);
            clearInvocations(notifier);
            clock.setNow(CANCEL_AT);

            Reservation cancelled = library.cancelReservation("R1", "M2");

            assertAll(
                    () -> assertSame(samsReservation, cancelled),
                    () -> assertEquals(ReservationStatus.CANCELLED, samsReservation.getStatus()),
                    () -> assertFalse(samsReservation.isActive()),
                    () -> assertTrue(samsReservation.isFulfilled()),
                    () -> assertSame(copy, samsReservation.getFulfilledBy().orElseThrow()),
                    () -> assertEquals(READY_AT, samsReservation.getReadyAt().orElseThrow()),
                    () -> assertEquals(PICKUP_DEADLINE, samsReservation.getPickupDeadline().orElseThrow()),
                    () -> assertEquals(ReservationStatus.READY, paulsReservation.getStatus()),
                    () -> assertSame(copy, paulsReservation.getFulfilledBy().orElseThrow()),
                    () -> assertEquals(library.now(), paulsReservation.getReadyAt().orElseThrow()),
                    () -> assertEquals(CANCEL_AT, paulsReservation.getReadyAt().orElseThrow()),
                    () -> assertEquals(LocalDateTime.of(2026, 1, 9, 12, 0), paulsReservation.getPickupDeadline().orElseThrow()),
                    () -> assertEquals(CopyStatus.RESERVED, copy.getStatus()));
            verify(notifier, times(1)).send(same(paul), contains("2026-01-09T12:00"));
            verifyNoMoreInteractions(notifier);                                     // nothing to Sam
        }

        @ParameterizedTest(name = "[{index}] then {0} borrows the released copy")
        @ValueSource(strings = {"M2", "M3"})
        void withNobodyWaitingTheReleasedCopyBecomesAvailable(String borrowerId) {  // CA4, K4
            Reservation reservation = samsReadyReservation();
            BookCopy copy = effectiveJava.getCopies().get(0);
            clearInvocations(notifier);
            clock.setNow(CANCEL_AT);

            library.cancelReservation("R1", "M2");

            assertEquals(ReservationStatus.CANCELLED, reservation.getStatus());
            assertEquals(CopyStatus.AVAILABLE, copy.getStatus());
            assertEquals(1, effectiveJava.availableCopies());
            assertThrows(IllegalStateException.class, () -> library.reserve(EJ, "M2"));
            Loan loan = library.borrow(EJ, borrowerId);
            assertSame(copy, loan.getCopy());
            assertEquals(borrowerId, loan.getMember().getId());
            verifyNoInteractions(notifier);
        }

        @ParameterizedTest(name = "[{index}] cancel at {0} -> {1}")
        @CsvSource({
                "2026-01-07T23:59, CANCELLED",
                "2026-01-08T00:00, CANCELLED",     // K5: exactly at the deadline
                "2026-01-08T00:01, EXPIRED"        // K6: expires at the start of the call, then ISE
        })
        void cancellingIsPossibleUntilThePickupDeadlineIncluded(LocalDateTime moment,      // CA6, R3, R4, K5, K6
                                                                ReservationStatus expected) {
            List<Reservation> queue = samReadyPaulWaiting();
            Reservation paulsReservation = queue.get(1);
            clearInvocations(notifier);
            clock.setNow(moment);

            if (expected == ReservationStatus.CANCELLED) {
                assertSame(queue.get(0), library.cancelReservation("R1", "M2"));
            } else {
                assertThrows(IllegalStateException.class, () -> library.cancelReservation("R1", "M2"));
            }

            assertAll(
                    () -> assertEquals(expected, queue.get(0).getStatus()),
                    () -> assertEquals(ReservationStatus.READY, paulsReservation.getStatus()),
                    () -> assertEquals(moment, paulsReservation.getReadyAt().orElseThrow()),
                    () -> assertEquals(moment.plusHours(72), paulsReservation.getPickupDeadline().orElseThrow()),
                    () -> assertEquals(CopyStatus.RESERVED, effectiveJava.getCopies().get(0).getStatus()));
            int expiryNotices = expected == ReservationStatus.EXPIRED ? 1 : 0;
            verify(notifier, times(expiryNotices)).send(same(sam), contains("expiré"));
            verify(notifier).send(same(paul), contains("Effective Java"));
            verifyNoMoreInteractions(notifier);
        }

        /** Brings Sam's reservation R1 on Effective Java to a final status through the facade. */
        private Reservation samsReservationIn(String state) {
            return switch (state) {
                case "COLLECTED" -> {
                    Reservation r = samsReadyReservation();
                    library.borrow(EJ, "M2");
                    yield r;
                }
                case "CANCELLED_FROM_WAITING" -> {
                    library.borrow(EJ, "M1");
                    Reservation r = library.reserve(EJ, "M2");
                    library.cancelReservation("R1", "M2");
                    yield r;
                }
                case "CANCELLED_FROM_READY" -> {
                    Reservation r = samsReadyReservation();
                    library.cancelReservation("R1", "M2");
                    yield r;
                }
                case "EXPIRED" -> {
                    Reservation r = samsReadyReservation();
                    clock.setNow(PICKUP_DEADLINE.plusMinutes(1));
                    library.expireReservations();
                    yield r;
                }
                default -> throw new AssertionError(state);
            };
        }

        @ParameterizedTest(name = "[{index}] {0} -> ISE, still {1}")
        @CsvSource({
                "COLLECTED,              COLLECTED",    // K8
                "CANCELLED_FROM_WAITING, CANCELLED",    // K7
                "CANCELLED_FROM_READY,   CANCELLED",    // K7
                "EXPIRED,                EXPIRED"
        })
        void finalReservationsCannotBeCancelled(String state, ReservationStatus status) {   // CA7, R4, K7, K8
            Reservation reservation = samsReservationIn(state);
            BookCopy copy = effectiveJava.getCopies().get(0);
            CopyStatus copyBefore = copy.getStatus();
            List<LoanStatus> loansBefore = library.getLoans().stream().map(Loan::getStatus).toList();
            List<Book> samsBooksBefore = List.copyOf(sam.getBorrowedBooks());
            clearInvocations(notifier);

            assertThrows(IllegalStateException.class, () -> library.cancelReservation("R1", "M2"));

            assertAll(
                    () -> assertEquals(status, reservation.getStatus()),
                    () -> assertEquals(copyBefore, copy.getStatus()),
                    () -> assertEquals(loansBefore, library.getLoans().stream().map(Loan::getStatus).toList()),
                    () -> assertEquals(samsBooksBefore, sam.getBorrowedBooks()),
                    () -> assertEquals(1, library.getReservations().size()));
            verifyNoInteractions(notifier);
        }

        @Test
        void cancellingACollectedReservationLeavesTheLoanActive() {                 // CA7, K8
            Reservation reservation = samsReadyReservation();
            Loan samsLoan = library.borrow(EJ, "M2");

            assertThrows(IllegalStateException.class, () -> library.cancelReservation("R1", "M2"));

            assertEquals(ReservationStatus.COLLECTED, reservation.getStatus());
            assertEquals(LoanStatus.ACTIVE, samsLoan.getStatus());
            assertEquals(CopyStatus.BORROWED, samsLoan.getCopy().getStatus());
        }

        @ParameterizedTest(name = "[{index}] cancelReservation(<{0}>, <{1}>) -> IAE")
        @CsvSource(value = {
                "R99,   M2",
                "NULL,  M2",
                "'',    M2",
                "'   ', M2",
                "R1,    M99",
                "R1,    NULL",
                "R1,    ''",
                "R1,    M3",       // K9: Paul cancels Sam's reservation
                "R2,    M2",       // Sam cancels Paul's reservation
                "R1,    M1"        // Alice has no reservation at all
        }, nullValues = "NULL")
        void invalidArgumentsThrowWithoutChangingAnythingOrExpiring(String reservationId, String memberId) {  // CA8, R2, K9, K10
            List<Reservation> queue = samReadyPaulWaiting();
            clearInvocations(notifier);
            clock.setNow(PICKUP_DEADLINE.plusDays(1));                              // R1 is past its deadline

            assertThrows(IllegalArgumentException.class, () -> library.cancelReservation(reservationId, memberId));

            assertAll(
                    () -> assertEquals(ReservationStatus.READY, queue.get(0).getStatus()),
                    () -> assertEquals(ReservationStatus.WAITING, queue.get(1).getStatus()),
                    () -> assertEquals(CopyStatus.RESERVED, effectiveJava.getCopies().get(0).getStatus()),
                    () -> assertEquals(queue, library.getReservations()));
            verifyNoInteractions(notifier);
        }

        @ParameterizedTest(name = "[{index}] cancelReservation({0}, {1}) -> \"{2}\"")
        @CsvSource({
                "R99, M99, No reservation",        // the reservation is checked first
                "R1,  M99, No member",             // then the member
                "R1,  M3,  does not belong"        // then the holder
        })
        void argumentsAreCheckedInTheSpecifiedOrder(String reservationId, String memberId, String fragment) {  // R2
            samThenPaulWaiting();

            IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                    () -> library.cancelReservation(reservationId, memberId));

            assertTrue(e.getMessage().contains(fragment), e.getMessage());
        }

        @Test
        void holderCheckComesBeforeTheFinalStatusCheck() {                          // R2 before R4
            samThenPaulWaiting();
            library.cancelReservation("R1", "M2");

            assertThrows(IllegalArgumentException.class, () -> library.cancelReservation("R1", "M3"));
            assertThrows(IllegalStateException.class, () -> library.cancelReservation("R1", "M2"));
        }

        @Test
        void cancellingAReadyReservationWhoseCopyWasLostLeavesTheCopyLost() {      // CA9, R6, K11
            List<Reservation> queue = samReadyPaulWaiting();
            BookCopy copy = effectiveJava.getCopies().get(0);
            copy.markLost();
            clearInvocations(notifier);

            Reservation cancelled = library.cancelReservation("R1", "M2");

            assertAll(
                    () -> assertEquals(ReservationStatus.CANCELLED, cancelled.getStatus()),
                    () -> assertTrue(cancelled.isFulfilled()),
                    () -> assertEquals(CopyStatus.LOST, copy.getStatus()),
                    () -> assertEquals(ReservationStatus.WAITING, queue.get(1).getStatus()),
                    () -> assertTrue(queue.get(1).getFulfilledBy().isEmpty()));
            verifyNoInteractions(notifier);
        }

        @Test
        void cancellingDoesNotReleaseACopyStillHeldByAnotherReadyReservation() {   // R6 guard shared with expiration
            List<Reservation> queue = samReadyPaulWaiting();                        // READY for Sam until 01-08
            BookCopy copy = effectiveJava.getCopies().get(0);
            copy.releaseReservation();                                              // bypasses the facade
            clock.setNow(LocalDateTime.of(2026, 1, 6, 0, 0));
            library.copyBecameAvailable(copy);                                      // READY for Paul until 01-09
            clearInvocations(notifier);
            clock.setNow(CANCEL_AT);

            library.cancelReservation("R1", "M2");

            assertEquals(ReservationStatus.CANCELLED, queue.get(0).getStatus());
            assertEquals(ReservationStatus.READY, queue.get(1).getStatus());
            assertEquals(LocalDateTime.of(2026, 1, 6, 0, 0), queue.get(1).getReadyAt().orElseThrow());
            assertEquals(CopyStatus.RESERVED, copy.getStatus());
            verifyNoInteractions(notifier);
            assertSame(copy, library.borrow(EJ, "M3").getCopy());
        }

        @ParameterizedTest(name = "[{index}] cancelling the {0} reservation frees a slot")
        @EnumSource(value = ReservationStatus.class, names = {"READY", "WAITING"})
        void cancellingFreesASlotUnderTheReservationLimit(ReservationStatus cancelledStatus) {  // CA11, R10, K12
            for (int i = 0; i < 4; i++) {
                extraBookHeldByPaul(i);
            }
            Reservation ready = library.reserve("isbn-0", "M2");
            Reservation waiting = library.reserve("isbn-1", "M2");
            library.reserve("isbn-2", "M2");
            library.giveBack("isbn-0-1");                                           // Sam: 1 READY + 2 WAITING
            assertEquals(ReservationStatus.READY, ready.getStatus());
            assertThrows(IllegalStateException.class, () -> library.reserve("isbn-3", "M2"));

            Reservation toCancel = cancelledStatus == ReservationStatus.READY ? ready : waiting;
            library.cancelReservation(toCancel.getId(), "M2");

            Reservation fourth = library.reserve("isbn-3", "M2");
            assertEquals(ReservationStatus.WAITING, fourth.getStatus());
            assertEquals(ReservationStatus.CANCELLED, toCancel.getStatus());
        }

        @Test
        void cancellingTheOnlyWaitingReservationUnblocksRenewal() {                // CA12, R10, K13
            Loan loan = library.borrow(EJ, "M1");
            library.reserve(EJ, "M2");
            assertThrows(IllegalStateException.class, () -> library.renew(copyIdOf(effectiveJava)));

            library.cancelReservation("R1", "M2");
            library.renew(copyIdOf(effectiveJava));

            assertEquals(DUE.plusDays(14), loan.getDueDate());
            assertEquals(1, loan.getRenewals());
            verifyNoInteractions(notifier);
        }

        @Test
        void cancellingAReadyReservationCanUnblockRenewal() {                       // CA12, K14
            BookCopy first = effectiveJava.getCopies().get(0);
            BookCopy second = librarian.addCopy(effectiveJava);
            library.borrow(EJ, "M1");                                               // first
            Loan secondLoan = library.borrow(EJ, "M1");                             // second
            assertSame(second, secondLoan.getCopy());
            Reservation samsReservation = library.reserve(EJ, "M2");
            Reservation paulsReservation = library.reserve(EJ, "M3");
            library.giveBack(first.getCopyId());                                    // R1 READY, R2 WAITING
            assertThrows(IllegalStateException.class, () -> library.renew(second.getCopyId()));

            library.cancelReservation("R1", "M2");

            assertEquals(ReservationStatus.CANCELLED, samsReservation.getStatus());
            assertEquals(ReservationStatus.READY, paulsReservation.getStatus());
            assertSame(first, paulsReservation.getFulfilledBy().orElseThrow());
            assertTrue(library.getReservations().stream().noneMatch(Reservation::isActive));
            library.renew(second.getCopyId());
            assertEquals(1, secondLoan.getRenewals());
            assertEquals(DUE.plusDays(14), secondLoan.getDueDate());
        }

        @Test
        void memberCanReserveTheBookAgainAfterCancellingAReadyReservation() {      // CA13, R10, K15
            List<Reservation> queue = samReadyPaulWaiting();
            clock.setNow(CANCEL_AT);
            library.cancelReservation("R1", "M2");                                  // C goes to Paul

            Reservation again = library.reserve(EJ, "M2");

            assertEquals(ReservationStatus.WAITING, again.getStatus());
            assertEquals("R3", again.getId());
            assertEquals(List.of(queue.get(0), queue.get(1), again), library.getReservations());

            library.borrow(EJ, "M3");                                               // Paul collects
            library.giveBack(copyIdOf(effectiveJava));                              // Sam is next in line
            assertEquals(ReservationStatus.READY, again.getStatus());
        }

        @Test
        void findReservationReturnsTheReservationWithThisId() {                     // CA14, R11, K16
            List<Reservation> queue = samThenPaulWaiting();

            assertSame(queue.get(0), library.findReservation("R1").orElseThrow());
            assertSame(queue.get(1), library.findReservation("R2").orElseThrow());

            library.cancelReservation("R1", "M2");

            assertSame(queue.get(0), library.findReservation("R1").orElseThrow());
        }

        @ParameterizedTest(name = "[{index}] findReservation(<{0}>) is empty")
        @CsvSource(value = {"R99", "NULL", "''", "'   '"}, nullValues = "NULL")
        void findReservationIsEmptyForAnUnknownOrNullId(String reservationId) {    // CA14, R11, K16
            samThenPaulWaiting();

            assertTrue(library.findReservation(reservationId).isEmpty());
        }

        @Test
        void cancelledReservationStaysInTheUnmodifiableHistory() {                  // CA16, R11
            List<Reservation> queue = samReadyPaulWaiting();
            Reservation cancelled = library.cancelReservation("R1", "M2");

            assertEquals(queue, library.getReservations());
            assertTrue(library.getReservations().contains(cancelled));
            assertThrows(UnsupportedOperationException.class, () -> library.getReservations().add(cancelled));
            assertThrows(UnsupportedOperationException.class, () -> library.getReservations().remove(cancelled));
        }
    }
}
