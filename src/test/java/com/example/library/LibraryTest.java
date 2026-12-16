package com.example.library;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class LibraryTest {

    private Library library;
    private Book effectiveJava;
    private Book javaPuzzlers;
    private Book cleanCode;
    private Member alice;
    private Member bob;

    @BeforeEach
    void setUp() {
        library = new Library();
        alice = new Member("Alice");
        bob = new Member("Bob");
        effectiveJava = new Book("978-0134685991", "Effective Java", "Joshua Bloch", 2018);
        javaPuzzlers = new Book("978-0321336781", "Java Puzzlers", "Joshua Bloch", 2005);
        cleanCode = new Book("978-0132350884", "Clean Code", "Robert C. Martin", 2008);
        library.addBook(effectiveJava);
        library.addBook(javaPuzzlers);
        library.addBook(cleanCode);
    }

    @Test
    void newLibraryIsEmpty() {
        Library empty = new Library();

        assertEquals(0, empty.getTotalBooks());
        assertTrue(empty.getAvailableBooks().isEmpty());
    }

    @Test
    void addBookIncreasesTotal() {
        library.addBook(new Book("978-1617294945", "Spring in Action", "Craig Walls", 2018));

        assertEquals(4, library.getTotalBooks());
    }

    @Test
    void addNullBookThrows() {
        assertThrows(IllegalArgumentException.class, () -> library.addBook(null));
        assertEquals(3, library.getTotalBooks());
    }

    @Test
    void findByIsbnReturnsMatchingBook() {
        Optional<Book> found = library.findByIsbn("978-0132350884");

        assertTrue(found.isPresent());
        assertSame(cleanCode, found.get());
    }

    @Test
    void findByIsbnReturnsEmptyWhenUnknown() {
        assertTrue(library.findByIsbn("000-0000000000").isEmpty());
    }

    @Test
    void findByAuthorReturnsAllBooksOfAuthor() {
        List<Book> found = library.findByAuthor("Joshua Bloch");

        assertEquals(2, found.size());
        assertTrue(found.containsAll(List.of(effectiveJava, javaPuzzlers)));
    }

    @Test
    void findByAuthorReturnsEmptyListWhenUnknown() {
        assertTrue(library.findByAuthor("Unknown Author").isEmpty());
    }

    @Test
    void borrowBookMarksBookAsBorrowed() {
        library.borrowBook("978-0134685991", alice);

        assertTrue(effectiveJava.isBorrowed());
    }

    @Test
    void borrowUnknownBookThrows() {
        assertThrows(IllegalArgumentException.class, () -> library.borrowBook("000-0000000000", alice));
    }

    @Test
    void borrowAlreadyBorrowedBookThrows() {
        library.borrowBook("978-0134685991", alice);

        assertThrows(IllegalStateException.class, () -> library.borrowBook("978-0134685991", alice));
    }

    @Test
    void returnBookMarksBookAsAvailable() {
        library.borrowBook("978-0134685991", alice);

        library.returnBook("978-0134685991", alice);

        assertFalse(effectiveJava.isBorrowed());
    }

    @Test
    void returnUnknownBookThrows() {
        assertThrows(IllegalArgumentException.class, () -> library.returnBook("000-0000000000", alice));
    }

    @Test
    void returnNotBorrowedBookThrows() {
        assertThrows(IllegalStateException.class, () -> library.returnBook("978-0134685991", alice));
    }

    @Test
    void availableBooksExcludeBorrowedOnes() {
        library.borrowBook("978-0134685991", alice);

        List<Book> available = library.getAvailableBooks();

        assertEquals(2, available.size());
        assertFalse(available.contains(effectiveJava));
        assertEquals(3, library.getTotalBooks());
    }

    @Test
    void availableBooksIncludeReturnedOnes() {
        library.borrowBook("978-0134685991", alice);
        library.returnBook("978-0134685991", alice);

        assertEquals(3, library.getAvailableBooks().size());
    }

    @Test
    void borrowBookAddsBookToMemberAndRecordsBorrower() {
        library.borrowBook("978-0134685991", alice);
        library.borrowBook("978-0132350884", alice);

        assertEquals(List.of(effectiveJava, cleanCode), alice.getBorrowedBooks());
        assertSame(alice, library.getBorrower("978-0134685991").orElseThrow());
    }

    @Test
    void returnBookRemovesBookFromMemberAndClearsBorrower() {
        library.borrowBook("978-0134685991", alice);
        library.borrowBook("978-0132350884", alice);

        library.returnBook("978-0134685991", alice);

        assertEquals(List.of(cleanCode), alice.getBorrowedBooks());
        assertTrue(library.getBorrower("978-0134685991").isEmpty());
    }

    @Test
    void borrowWithNullMemberThrows() {
        assertThrows(IllegalArgumentException.class, () -> library.borrowBook("978-0134685991", null));
        assertFalse(effectiveJava.isBorrowed());
    }

    @Test
    void returnWithNullMemberThrows() {
        library.borrowBook("978-0134685991", alice);

        assertThrows(IllegalArgumentException.class, () -> library.returnBook("978-0134685991", null));
        assertTrue(effectiveJava.isBorrowed());
    }

    @Test
    void borrowBookAlreadyBorrowedByAnotherMemberThrows() {
        library.borrowBook("978-0134685991", alice);

        assertThrows(IllegalStateException.class, () -> library.borrowBook("978-0134685991", bob));
        assertEquals(1, alice.getBorrowedBooks().size());
        assertEquals(0, bob.getBorrowedBooks().size());
    }

    @Test
    void returnBookByAnotherMemberThrows() {
        library.borrowBook("978-0134685991", alice);

        assertThrows(IllegalArgumentException.class, () -> library.returnBook("978-0134685991", bob));
        assertTrue(effectiveJava.isBorrowed());
        assertEquals(1, alice.getBorrowedBooks().size());
        assertEquals(0, bob.getBorrowedBooks().size());
    }

    @Test
    void memberCanBorrowUpToLimit() {
        library.addBook(new Book("978-1617294945", "Spring in Action", "Craig Walls", 2018));
        library.borrowBook("978-0134685991", alice);
        library.borrowBook("978-0321336781", alice);
        library.borrowBook("978-0132350884", alice);

        assertEquals(Library.MAX_BORROWED_BOOKS_PER_MEMBER, alice.getBorrowedBooks().size());
        assertThrows(IllegalStateException.class, () -> library.borrowBook("978-1617294945", alice));
        assertFalse(library.findByIsbn("978-1617294945").orElseThrow().isBorrowed());
        assertEquals(3, alice.getBorrowedBooks().size());
    }

    @Test
    void memberCanBorrowAgainAfterReturningUnderLimit() {
        library.addBook(new Book("978-1617294945", "Spring in Action", "Craig Walls", 2018));
        library.borrowBook("978-0134685991", alice);
        library.borrowBook("978-0321336781", alice);
        library.borrowBook("978-0132350884", alice);

        library.returnBook("978-0134685991", alice);
        library.borrowBook("978-1617294945", alice);

        assertEquals(3, alice.getBorrowedBooks().size());
    }

    @Test
    void limitIsPerMember() {
        library.addBook(new Book("978-1617294945", "Spring in Action", "Craig Walls", 2018));
        library.borrowBook("978-0134685991", alice);
        library.borrowBook("978-0321336781", alice);
        library.borrowBook("978-0132350884", alice);

        library.borrowBook("978-1617294945", bob);

        assertEquals(1, bob.getBorrowedBooks().size());
    }

    @Test
    void getBorrowerOfUnknownBookThrows() {
        assertThrows(IllegalArgumentException.class, () -> library.getBorrower("000-0000000000"));
    }

    @Test
    void returnedListsAreUnmodifiable() {
        assertThrows(UnsupportedOperationException.class,
                () -> library.getAvailableBooks().add(effectiveJava));
        assertThrows(UnsupportedOperationException.class,
                () -> library.findByAuthor("Joshua Bloch").clear());
    }
}
