package com.example.library;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.*;

/**
 * End-to-end scenario: a Student borrows both copies of a book, a Premium member reserves it,
 * the Student returns one copy 5 days late (fine 1.00), the Premium member is notified and borrows it.
 * Statuses, fines and available copies are checked after every step.
 */
@ExtendWith(MockitoExtension.class)
class LibraryScenarioTest {

    private static final LocalDate START = LocalDate.of(2026, 1, 5);
    private static final LocalDate DUE = LocalDate.of(2026, 1, 19);              // START + 14 days
    private static final LocalDate LATE_RETURN = DUE.plusDays(5);                // 2026-01-24

    @Mock
    private Notifier notifier;

    @Test
    void studentBorrowsBothCopiesPremiumReservesLateReturnFineNotificationThenPremiumBorrows() {
        // ---- Step 0: library with 3 books, 2 copies of Effective Java, a Student and a Premium member ----
        MutableClock clock = new MutableClock(START);
        Library library = new Library("Médiathèque", LoanPolicy.standard(), new StandardFineCalculator(), notifier, clock);
        Librarian claire = new Librarian("B1", "Claire", library);

        Book effectiveJava = TestBooks.book("978-0134685991", "Effective Java", "Joshua Bloch", 2018);
        Book cleanCode = TestBooks.book("978-0132350884", "Clean Code", "Robert C. Martin", 2008);
        Book puzzlers = TestBooks.book("978-0321336781", "Java Puzzlers", "Joshua Bloch", 2005);
        List.of(effectiveJava, cleanCode, puzzlers).forEach(library::addBook);
        BookCopy copy1 = effectiveJava.getCopies().get(0);
        BookCopy copy2 = claire.addCopy(effectiveJava);

        Member student = new StudentMember("S1", "Sam", "sam@univ.fr", "Université de Nantes");
        Member premium = new PremiumMember("P1", "Paul", "paul@example.com", LocalDate.of(2027, 12, 31));
        library.registerMember(student);
        library.registerMember(premium);

        assertAll("step 0: initial state",
                () -> assertEquals(3, library.getBooks().size()),
                () -> assertEquals(2, effectiveJava.availableCopies()),
                () -> assertEquals(1, cleanCode.availableCopies()),
                () -> assertEquals(1, puzzlers.availableCopies()),
                () -> assertEquals(CopyStatus.AVAILABLE, copy1.getStatus()),
                () -> assertEquals(CopyStatus.AVAILABLE, copy2.getStatus()),
                () -> assertEquals(5, student.maxLoans()),
                () -> assertEquals(10, premium.maxLoans()));

        // ---- Step 1: on 2026-01-05 the Student borrows both copies of Effective Java ----
        Loan studentLoan1 = library.borrow("978-0134685991", "S1");
        Loan studentLoan2 = library.borrow("978-0134685991", "S1");

        assertAll("step 1: both copies borrowed by the Student",
                () -> assertSame(copy1, studentLoan1.getCopy()),
                () -> assertSame(copy2, studentLoan2.getCopy()),
                () -> assertEquals(CopyStatus.BORROWED, copy1.getStatus()),
                () -> assertEquals(CopyStatus.BORROWED, copy2.getStatus()),
                () -> assertEquals(LoanStatus.ACTIVE, studentLoan1.getStatus()),
                () -> assertEquals(LoanStatus.ACTIVE, studentLoan2.getStatus()),
                () -> assertEquals(DUE, studentLoan1.getDueDate()),
                () -> assertEquals(DUE, studentLoan2.getDueDate()),
                () -> assertEquals(0, effectiveJava.availableCopies()),
                () -> assertEquals(List.of(effectiveJava, effectiveJava), student.getBorrowedBooks()),
                () -> assertEquals(Money.ZERO, student.unpaidFines()),
                () -> assertEquals(1, cleanCode.availableCopies()));
        assertThrows(IllegalStateException.class, () -> library.borrow("978-0134685991", "P1"),
                "no copy left for the Premium member");

        // ---- Step 2: three days later the Premium member reserves the book ----
        clock.advanceDays(3);
        Reservation reservation = library.reserve("978-0134685991", "P1");

        assertAll("step 2: active reservation, nobody notified yet",
                () -> assertTrue(reservation.isActive()),
                () -> assertFalse(reservation.isFulfilled()),
                () -> assertEquals(START.plusDays(3), reservation.getCreatedAt()),
                () -> assertSame(premium, reservation.getMember()),
                () -> assertEquals(0, effectiveJava.availableCopies()),
                () -> assertEquals(CopyStatus.BORROWED, copy1.getStatus()),
                () -> assertEquals(CopyStatus.BORROWED, copy2.getStatus()));
        verifyNoInteractions(notifier);
        assertThrows(IllegalStateException.class, () -> library.renew(copy1.getCopyId()),
                "the Student cannot renew a reserved book");

        // ---- Step 3: on 2026-01-24 (5 days late) the Student returns copy 1 ----
        clock.setToday(LATE_RETURN);
        assertTrue(studentLoan1.isOverdue(library.today()));
        library.giveBack(copy1.getCopyId());

        Fine fine = studentLoan1.getFine().orElseThrow();
        assertAll("step 3: late return, fine of 1.00, copy set aside for the Premium member",
                () -> assertEquals(LoanStatus.RETURNED, studentLoan1.getStatus()),
                () -> assertEquals(LATE_RETURN, studentLoan1.getReturnedAt()),
                () -> assertEquals(new BigDecimal("1.00"), fine.getAmount()),
                () -> assertFalse(fine.isPaid()),
                () -> assertEquals(new BigDecimal("1.00"), student.unpaidFines()),
                () -> assertEquals(List.of(effectiveJava), student.getBorrowedBooks()),
                () -> assertEquals(LoanStatus.ACTIVE, studentLoan2.getStatus()),
                () -> assertTrue(studentLoan2.isOverdue(library.today())),
                () -> assertEquals(CopyStatus.RESERVED, copy1.getStatus()),
                () -> assertEquals(CopyStatus.BORROWED, copy2.getStatus()),
                () -> assertEquals(0, effectiveJava.availableCopies(), "a reserved copy is not available"),
                () -> assertFalse(reservation.isActive()),
                () -> assertTrue(reservation.isFulfilled()),
                () -> assertSame(copy1, reservation.getFulfilledBy().orElseThrow()));

        // ---- the Premium member, and only them, is notified once ----
        verify(notifier, times(1)).send(same(premium), contains("Effective Java"));
        verify(notifier, never()).send(same(student), any());
        verifyNoMoreInteractions(notifier);

        // ---- the Student is blocked by the unpaid fine ----
        IllegalStateException blocked = assertThrows(IllegalStateException.class,
                () -> library.borrow("978-0132350884", "S1"));
        assertTrue(blocked.getMessage().contains("unpaid"));

        // ---- Step 4: the Premium member borrows the copy set aside for them ----
        Loan premiumLoan = library.borrow("978-0134685991", "P1");

        assertAll("step 4: the Premium member borrows the reserved copy",
                () -> assertSame(copy1, premiumLoan.getCopy()),
                () -> assertSame(premium, premiumLoan.getMember()),
                () -> assertEquals(LoanStatus.ACTIVE, premiumLoan.getStatus()),
                () -> assertEquals(LATE_RETURN, premiumLoan.getBorrowedAt()),
                () -> assertEquals(LATE_RETURN.plusDays(14), premiumLoan.getDueDate()),
                () -> assertEquals(CopyStatus.BORROWED, copy1.getStatus()),
                () -> assertEquals(CopyStatus.BORROWED, copy2.getStatus()),
                () -> assertEquals(0, effectiveJava.availableCopies()),
                () -> assertEquals(List.of(effectiveJava), premium.getBorrowedBooks()),
                () -> assertEquals(Money.ZERO, premium.unpaidFines()),
                () -> assertEquals(new BigDecimal("1.00"), student.unpaidFines()),
                () -> assertEquals(List.of(studentLoan2, premiumLoan), library.getActiveLoans()),
                () -> assertEquals(3, library.getLoans().size()),
                () -> assertEquals(1, cleanCode.availableCopies()),
                () -> assertEquals(1, puzzlers.availableCopies()));
        verifyNoMoreInteractions(notifier);
    }
}
