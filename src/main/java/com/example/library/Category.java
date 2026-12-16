package com.example.library;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class Category {

    private final String code;
    private final String label;
    private final List<Book> books = new ArrayList<>();

    public Category(String code, String label) {
        this.code = Validation.requireText(code, "Category code");
        this.label = Validation.requireText(label, "Category label");
    }

    public String getCode() {
        return code;
    }

    public String getLabel() {
        return label;
    }

    public List<Book> getBooks() {
        return Collections.unmodifiableList(books);
    }

    void addBook(Book book) {
        books.add(book);
    }

    @Override
    public String toString() {
        return label;
    }
}
