package com.example.library;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class Book {

    private final String isbn;
    private final String title;
    private final int publicationYear;
    private final Category category;
    private final List<Author> authors = new ArrayList<>();
    private final List<BookCopy> copies = new ArrayList<>();

    public Book(String isbn, String title, int publicationYear, Author author, Category category) {
        this.isbn = Validation.requireText(isbn, "ISBN");
        this.title = Validation.requireText(title, "Title");
        Validation.requireNonNull(author, "Author");
        this.category = Validation.requireNonNull(category, "Category");
        this.publicationYear = publicationYear;
        authors.add(author);
        author.addBook(this);
        category.addBook(this);
    }

    public String getIsbn() {
        return isbn;
    }

    public String getTitle() {
        return title;
    }

    public int getPublicationYear() {
        return publicationYear;
    }

    public Category getCategory() {
        return category;
    }

    public List<Author> getAuthors() {
        return Collections.unmodifiableList(authors);
    }

    public List<BookCopy> getCopies() {
        return Collections.unmodifiableList(copies);
    }

    public void addAuthor(Author author) {
        Validation.requireNonNull(author, "Author");
        if (authors.contains(author)) {
            throw new IllegalArgumentException(author.getName() + " is already an author of " + isbn);
        }
        authors.add(author);
        author.addBook(this);
    }

    public BookCopy addCopy(String copyId) {
        Validation.requireText(copyId, "Copy id");
        if (copies.stream().anyMatch(copy -> copy.getCopyId().equals(copyId))) {
            throw new IllegalArgumentException("Copy " + copyId + " already exists for book " + isbn);
        }
        BookCopy copy = new BookCopy(copyId, this);
        copies.add(copy);
        return copy;
    }

    /** Called by {@link Librarian#removeCopy(String)}, which checks the copy can be removed. */
    void removeCopy(BookCopy copy) {
        if (!copies.remove(copy)) {
            throw new IllegalArgumentException("Copy " + copy.getCopyId() + " does not belong to book " + isbn);
        }
    }

    public int availableCopies() {
        return (int) copies.stream()
                .filter(copy -> copy.getStatus() == CopyStatus.AVAILABLE)
                .count();
    }

    @Override
    public String toString() {
        return "Book{" +
                "isbn='" + isbn + '\'' +
                ", title='" + title + '\'' +
                ", authors=" + authors.stream().map(Author::getName).toList() +
                ", publicationYear=" + publicationYear +
                ", category='" + category.getLabel() + '\'' +
                ", availableCopies=" + availableCopies() + "/" + copies.size() +
                '}';
    }
}
