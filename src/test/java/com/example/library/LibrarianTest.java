package com.example.library;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class LibrarianTest {

    private static final LocalDate START = LocalDate.of(2026, 1, 5);

    private MutableClock clock;
    private RecordingNotifier notifier;
    private Library library;
    private Librarian claire;
    private Book effectiveJava;
    private Member alice;

    @BeforeEach
    void setUp() {
        clock = new MutableClock(START);
        notifier = new RecordingNotifier();
        library = new Library("Médiathèque", LoanPolicy.standard(), new StandardFineCalculator(), notifier, clock);
        claire = new Librarian("B1", "Claire", library);
        effectiveJava = TestBooks.book("978-0134685991", "Effective Java", "Joshua Bloch", 2018);
        library.addBook(effectiveJava);
        alice = new RegularMember("M1", "Alice", "alice@example.com");
        library.registerMember(alice);
    }

    /** Alice borrows the book and gives it back {@code daysLate} days after the due date. */
    private Fine lateReturn(int daysLate) {
        Loan loan = library.borrow("978-0134685991", "M1");
        clock.setToday(loan.getDueDate().plusDays(daysLate));
        library.giveBack(loan.getCopy().getCopyId());
        return loan.getFine().orElseThrow();
    }

    // ---- creation ----

    @Test
    void librarianWorksInTheLibrary() {
        assertEquals("B1", claire.getId());
        assertEquals("Claire", claire.getName());
        assertSame(library, claire.getLibrary());
        assertEquals(List.of(claire), library.getLibrarians());
        assertEquals(Money.ZERO, claire.getCollectedFines());
    }

    @Test
    void invalidLibrarianThrows() {
        assertThrows(IllegalArgumentException.class, () -> new Librarian(" ", "Claire", library));
        assertThrows(IllegalArgumentException.class, () -> new Librarian("B2", null, library));
        assertThrows(IllegalArgumentException.class, () -> new Librarian("B2", "Marc", null));
        assertEquals(1, library.getLibrarians().size());
    }

    // ---- addCopy ----

    @Test
    void addCopyGeneratesUniqueIdsAndMakesCopiesAvailable() {
        BookCopy second = claire.addCopy(effectiveJava);
        BookCopy third = claire.addCopy(effectiveJava);

        assertEquals("978-0134685991-2", second.getCopyId());
        assertEquals("978-0134685991-3", third.getCopyId());
        assertEquals(3, effectiveJava.availableCopies());
    }

    @Test
    void addCopyAfterRemovalDoesNotReuseAnExistingId() {
        claire.addCopy(effectiveJava);                                 // -2
        claire.addCopy(effectiveJava);                                 // -3
        claire.removeCopy("978-0134685991-2");                         // 2 copies left: -1 and -3

        BookCopy added = claire.addCopy(effectiveJava);

        assertEquals("978-0134685991-4", added.getCopyId());          // -3 is taken, so -4
        assertEquals(List.of("978-0134685991-1", "978-0134685991-3", "978-0134685991-4"),
                effectiveJava.getCopies().stream().map(BookCopy::getCopyId).toList());
    }

    @Test
    void addCopyToBookOutsideTheCatalogueThrows() {
        Book outside = TestBooks.book("978-0132350884", "Clean Code", "Robert C. Martin", 2008);

        assertThrows(IllegalArgumentException.class, () -> claire.addCopy(outside));
        assertThrows(IllegalArgumentException.class, () -> claire.addCopy(null));
        assertEquals(1, outside.getCopies().size());
    }

    @Test
    void addedCopyGoesToWaitingMember() {
        library.borrow("978-0134685991", "M1");
        Member sam = new StudentMember("M2", "Sam", "sam@univ.fr", "Université de Nantes");
        library.registerMember(sam);
        Reservation reservation = library.reserve("978-0134685991", "M2");

        BookCopy copy = claire.addCopy(effectiveJava);

        assertSame(copy, reservation.getFulfilledBy().orElseThrow());
        assertEquals(CopyStatus.RESERVED, copy.getStatus());
        assertSame(sam, notifier.sent.get(0).member());
    }

    // ---- removeCopy ----

    @ParameterizedTest(name = "[{index}] {0} copy can be removed")
    @EnumSource(value = CopyStatus.class, names = {"AVAILABLE", "LOST"})
    void removeAvailableOrLostCopy(CopyStatus status) {
        BookCopy copy = effectiveJava.getCopies().get(0);
        BookCopyTest.bringTo(copy, status);

        claire.removeCopy(copy.getCopyId());

        assertTrue(effectiveJava.getCopies().isEmpty());
    }

    @ParameterizedTest(name = "[{index}] {0} copy cannot be removed")
    @EnumSource(value = CopyStatus.class, names = {"BORROWED", "RESERVED"})
    void removeBorrowedOrReservedCopyThrows(CopyStatus status) {
        BookCopy copy = effectiveJava.getCopies().get(0);
        BookCopyTest.bringTo(copy, status);

        assertThrows(IllegalStateException.class, () -> claire.removeCopy(copy.getCopyId()));
        assertEquals(List.of(copy), effectiveJava.getCopies());
    }

    @Test
    void removeUnknownCopyThrows() {
        assertThrows(IllegalArgumentException.class, () -> claire.removeCopy("no-such-copy"));
        assertThrows(IllegalArgumentException.class, () -> claire.removeCopy(" "));
    }

    // ---- collectFine ----

    @ParameterizedTest(name = "[{index}] {0} days late -> collects {1}")
    @CsvSource({
            "1,   0.20",
            "10,  2.00",
            "100, 10.00"
    })
    void collectFineMarksItPaidAndAddsToTotal(int daysLate, BigDecimal amount) {
        Fine fine = lateReturn(daysLate);

        claire.collectFine(fine);

        assertTrue(fine.isPaid());
        assertEquals(amount, claire.getCollectedFines());
        assertEquals(Money.ZERO, alice.unpaidFines());
    }

    @Test
    void collectedFinesAddUp() {
        Fine first = lateReturn(10);                                   // 2.00
        claire.collectFine(first);                                     // otherwise Alice may not borrow again
        Fine second = lateReturn(1);                                   // 0.20

        claire.collectFine(second);

        assertEquals(new BigDecimal("2.20"), claire.getCollectedFines());
    }

    @Test
    void collectPaidFineThrows() {
        Fine fine = lateReturn(10);
        claire.collectFine(fine);

        assertThrows(IllegalStateException.class, () -> claire.collectFine(fine));
        assertEquals(new BigDecimal("2.00"), claire.getCollectedFines());
    }

    // ---- edge cases not covered above ----

    @Test
    void addCopyToABookWithTheSameIsbnButNotInTheCatalogueThrows() {
        Book twin = TestBooks.book("978-0134685991", "Effective Java", "Joshua Bloch", 2018);

        assertThrows(IllegalArgumentException.class, () -> claire.addCopy(twin));
        assertEquals(1, twin.getCopies().size());
        assertEquals(1, effectiveJava.getCopies().size());
    }

    @Test
    void addedCopyGoesOnlyToTheOldestWaitingMember() {
        library.borrow("978-0134685991", "M1");
        Member sam = new StudentMember("M2", "Sam", "sam@univ.fr", "Université de Nantes");
        Member paul = new PremiumMember("M3", "Paul", "paul@example.com", LocalDate.of(2027, 12, 31));
        library.registerMember(sam);
        library.registerMember(paul);
        Reservation samsReservation = library.reserve("978-0134685991", "M2");
        Reservation paulsReservation = library.reserve("978-0134685991", "M3");

        BookCopy copy = claire.addCopy(effectiveJava);

        assertSame(copy, samsReservation.getFulfilledBy().orElseThrow());
        assertTrue(paulsReservation.isActive());
        assertEquals(1, notifier.sent.size());
    }

    @Test
    void removedCopyIsNoLongerKnownToTheLibrary() {
        BookCopy extra = claire.addCopy(effectiveJava);

        claire.removeCopy(extra.getCopyId());

        assertThrows(IllegalArgumentException.class, () -> claire.removeCopy(extra.getCopyId()));
        assertThrows(IllegalArgumentException.class, () -> library.giveBack(extra.getCopyId()));
    }

    @Test
    void removingTheLastCopyMakesTheBookUnborrowable() {
        claire.removeCopy("978-0134685991-1");

        assertTrue(effectiveJava.getCopies().isEmpty());
        assertThrows(IllegalStateException.class, () -> library.borrow("978-0134685991", "M1"));
    }

    @Test
    void newLibrarianHasCollectedZeroWithTwoDecimals() {
        assertEquals(new BigDecimal("0.00"), claire.getCollectedFines());
    }

    /**
     * The generated id must be unique across the library, not only within the book: otherwise a copy
     * of another book named {@code <isbn>-<n>} would make both copies unreachable ("Several copies").
     */
    @Test
    void generatedCopyIdIsUniqueAcrossTheLibrary() {
        Book cleanCode = TestBooks.book("978-0132350884", "Clean Code", "Robert C. Martin", 2008);
        cleanCode.addCopy("978-0134685991-2");                          // manual id that looks generated
        library.addBook(cleanCode);

        BookCopy copy = claire.addCopy(effectiveJava);

        assertNotEquals("978-0134685991-2", copy.getCopyId());
        assertSame(copy, library.requireCopy(copy.getCopyId()));
    }

    @Test
    void collectFineFromAnotherLibraryOrNullThrows() {
        Fine foreign = new Fine("F-X", new BigDecimal("3.00"));

        assertThrows(IllegalArgumentException.class, () -> claire.collectFine(foreign));
        assertThrows(IllegalArgumentException.class, () -> claire.collectFine(null));
        assertFalse(foreign.isPaid());
        assertEquals(Money.ZERO, claire.getCollectedFines());
    }
}
