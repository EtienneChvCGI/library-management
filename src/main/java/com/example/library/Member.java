package com.example.library;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class Member {

    private final String name;
    private final List<Book> borrowedBooks = new ArrayList<>();

    public Member(String name) {
        this.name = name;
    }

    public String getName() {
        return name;
    }

    public List<Book> getBorrowedBooks() {
        return Collections.unmodifiableList(borrowedBooks);
    }

    void addBorrowedBook(Book book) {
        borrowedBooks.add(book);
    }

    void removeBorrowedBook(Book book) {
        if (!borrowedBooks.remove(book)) {
            throw new IllegalStateException(name + " has not borrowed book " + book.getIsbn());
        }
    }

    @Override
    public String toString() {
        return "Member{" +
                "name='" + name + '\'' +
                ", borrowedBooks=" + borrowedBooks.stream().map(Book::getTitle).toList() +
                '}';
    }
}
