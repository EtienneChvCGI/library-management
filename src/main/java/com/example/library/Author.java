package com.example.library;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class Author {

    private final String id;
    private final String name;
    private final int birthYear;
    private final List<Book> books = new ArrayList<>();

    public Author(String id, String name, int birthYear) {
        this.id = Validation.requireText(id, "Author id");
        this.name = Validation.requireText(name, "Author name");
        this.birthYear = birthYear;
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public int getBirthYear() {
        return birthYear;
    }

    public List<Book> getBooks() {
        return Collections.unmodifiableList(books);
    }

    void addBook(Book book) {
        books.add(book);
    }

    @Override
    public String toString() {
        return name;
    }
}
