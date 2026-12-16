package com.example.library;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MemberTest {

    private Member member;
    private Book book;

    @BeforeEach
    void setUp() {
        member = new Member("Alice");
        book = new Book("978-0134685991", "Effective Java", "Joshua Bloch", 2018);
    }

    @Test
    void newMemberHasNameAndNoBorrowedBook() {
        assertEquals("Alice", member.getName());
        assertTrue(member.getBorrowedBooks().isEmpty());
    }

    @Test
    void addAndRemoveBorrowedBook() {
        member.addBorrowedBook(book);
        assertEquals(List.of(book), member.getBorrowedBooks());

        member.removeBorrowedBook(book);
        assertTrue(member.getBorrowedBooks().isEmpty());
    }

    @Test
    void removeBookNotBorrowedThrows() {
        assertThrows(IllegalStateException.class, () -> member.removeBorrowedBook(book));
    }

    @Test
    void borrowedBooksListIsUnmodifiable() {
        assertThrows(UnsupportedOperationException.class, () -> member.getBorrowedBooks().add(book));
    }

    @Test
    void toStringContainsNameAndBorrowedTitles() {
        assertEquals("Member{name='Alice', borrowedBooks=[]}", member.toString());

        member.addBorrowedBook(book);

        assertEquals("Member{name='Alice', borrowedBooks=[Effective Java]}", member.toString());
    }
}
