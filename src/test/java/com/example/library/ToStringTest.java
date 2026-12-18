package com.example.library;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

/** toString() is used in logs and in the demo: check it shows the key fields. */
class ToStringTest {

    private static final LocalDate START = LocalDate.of(2026, 1, 5);

    @Test
    void authorAndCategoryShowTheirName() {
        assertEquals("Joshua Bloch", new Author("A1", "Joshua Bloch", 1961).toString());
        assertEquals("Informatique", new Category("INFO", "Informatique").toString());
    }

    @Test
    void bookCopyShowsIdIsbnAndStatus() {
        BookCopy copy = TestBooks.book("978-0134685991", "Effective Java", "Joshua Bloch", 2018).getCopies().get(0);

        assertEquals("BookCopy{copyId='978-0134685991-1', isbn='978-0134685991', status=AVAILABLE}", copy.toString());
    }

    @Test
    void fineShowsAmountAndPaidFlag() {
        assertEquals("Fine{id='F1', amount=2.00, paid=false}", new Fine("F1", new BigDecimal("2")).toString());
    }

    @Test
    void loanShowsDatesStatusAndRenewals() {
        Member alice = new RegularMember("M1", "Alice", "alice@example.com");
        BookCopy copy = TestBooks.book("978-0134685991", "Effective Java", "Joshua Bloch", 2018).getCopies().get(0);
        Loan loan = new Loan("L1", copy, alice, START, LoanPolicy.standard());

        String text = loan.toString();

        assertTrue(text.contains("id='L1'"));
        assertTrue(text.contains("copy='978-0134685991-1'"));
        assertTrue(text.contains("member='Alice'"));
        assertTrue(text.contains("dueDate=2026-01-19"));
        assertTrue(text.contains("returnedAt=null"));
        assertTrue(text.contains("status=ACTIVE"));
    }

    @Test
    void reservationShowsFulfillingCopyOnlyOnceFulfilled() {
        Member sam = new StudentMember("M2", "Sam", "sam@univ.fr", "Université de Nantes");
        Book book = TestBooks.book("978-0134685991", "Effective Java", "Joshua Bloch", 2018);
        Reservation reservation = new Reservation("R1", sam, book, START, new RecordingNotifier());

        assertTrue(reservation.toString().contains("status=WAITING, fulfilledBy=null"));

        reservation.fulfill(book.getCopies().get(0), START.atStartOfDay());

        assertTrue(reservation.toString().contains("status=READY, fulfilledBy=978-0134685991-1"));
    }

    @Test
    void librarianShowsLibraryName() {
        Library library = new Library("Médiathèque", LoanPolicy.standard(), new StandardFineCalculator(),
                new RecordingNotifier(), new MutableClock(START));

        assertEquals("Librarian{id='B1', name='Claire', library='Médiathèque'}",
                new Librarian("B1", "Claire", library).toString());
    }
}
