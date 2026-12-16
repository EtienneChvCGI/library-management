package com.example.library;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public class Library {

    public static final int MAX_BORROWED_BOOKS_PER_MEMBER = 3;

    private final List<Book> books = new ArrayList<>();
    private final Map<Book, Member> borrowers = new HashMap<>();

    public void addBook(Book book) {
        if (book == null) {
            throw new IllegalArgumentException("Book must not be null");
        }
        books.add(book);
    }

    public Optional<Book> findByIsbn(String isbn) {
        return books.stream()
                .filter(book -> book.getIsbn().equals(isbn))
                .findFirst();
    }

    public List<Book> findByAuthor(String author) {
        return books.stream()
                .filter(book -> book.getAuthor().equals(author))
                .toList();
    }

    public void borrowBook(String isbn, Member member) {
        requireMember(member);
        Book book = getExistingBook(isbn);
        if (book.isBorrowed()) {
            throw new IllegalStateException("Book " + isbn + " is already borrowed");
        }
        if (member.getBorrowedBooks().size() >= MAX_BORROWED_BOOKS_PER_MEMBER) {
            throw new IllegalStateException(member.getName() + " has already borrowed "
                    + MAX_BORROWED_BOOKS_PER_MEMBER + " books");
        }
        book.borrow();
        borrowers.put(book, member);
        member.addBorrowedBook(book);
    }

    public void returnBook(String isbn, Member member) {
        requireMember(member);
        Book book = getExistingBook(isbn);
        if (!book.isBorrowed()) {
            throw new IllegalStateException("Book " + isbn + " is not borrowed");
        }
        if (borrowers.get(book) != member) {
            throw new IllegalArgumentException(
                    "Book " + isbn + " is not borrowed by " + member.getName());
        }
        book.returnBook();
        borrowers.remove(book);
        member.removeBorrowedBook(book);
    }

    public Optional<Member> getBorrower(String isbn) {
        return Optional.ofNullable(borrowers.get(getExistingBook(isbn)));
    }

    public int getTotalBooks() {
        return books.size();
    }

    public List<Book> getAvailableBooks() {
        return books.stream()
                .filter(book -> !book.isBorrowed())
                .toList();
    }

    private static void requireMember(Member member) {
        if (member == null) {
            throw new IllegalArgumentException("Member must not be null");
        }
    }

    private Book getExistingBook(String isbn) {
        return findByIsbn(isbn)
                .orElseThrow(() -> new IllegalArgumentException("No book found with ISBN " + isbn));
    }
}
