package com.example.library;

/** Builds books for tests: one author, a shared category and a single copy. */
final class TestBooks {

    static final Category CATEGORY = new Category("INFO", "Informatique");

    private TestBooks() {
    }

    static Book book(String isbn, String title, String authorName, int year) {
        Book book = new Book(isbn, title, year, new Author("id-" + authorName, authorName, 1960), CATEGORY);
        book.addCopy(isbn + "-1");
        return book;
    }
}
