package com.example.library;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BookTest {

    private Book book;

    @BeforeEach
    void setUp() {
        book = new Book("978-0134685991", "Effective Java", "Joshua Bloch", 2018);
    }

    @Test
    void constructorSetsFieldsAndBookIsNotBorrowed() {
        assertEquals("978-0134685991", book.getIsbn());
        assertEquals("Effective Java", book.getTitle());
        assertEquals("Joshua Bloch", book.getAuthor());
        assertEquals(2018, book.getPublicationYear());
        assertFalse(book.isBorrowed());
    }

    @Test
    void borrowMarksBookAsBorrowed() {
        book.borrow();

        assertTrue(book.isBorrowed());
    }

    @Test
    void borrowTwiceThrows() {
        book.borrow();

        assertThrows(IllegalStateException.class, book::borrow);
        assertTrue(book.isBorrowed());
    }

    @Test
    void returnBookMarksBookAsAvailable() {
        book.borrow();

        book.returnBook();

        assertFalse(book.isBorrowed());
    }

    @Test
    void returnBookWhenNotBorrowedThrows() {
        assertThrows(IllegalStateException.class, book::returnBook);
        assertFalse(book.isBorrowed());
    }

    @Test
    void bookCanBeBorrowedAgainAfterReturn() {
        book.borrow();
        book.returnBook();

        book.borrow();

        assertTrue(book.isBorrowed());
    }

    @Test
    void toStringContainsAllFields() {
        String text = book.toString();

        assertTrue(text.contains("978-0134685991"));
        assertTrue(text.contains("Effective Java"));
        assertTrue(text.contains("Joshua Bloch"));
        assertTrue(text.contains("2018"));
        assertTrue(text.contains("isBorrowed=false"));
    }
}
