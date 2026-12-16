package com.example.library;

public class Book {

    private final String isbn;
    private final String title;
    private final String author;
    private final int publicationYear;
    private boolean isBorrowed;

    public Book(String isbn, String title, String author, int publicationYear) {
        this.isbn = isbn;
        this.title = title;
        this.author = author;
        this.publicationYear = publicationYear;
        this.isBorrowed = false;
    }

    public String getIsbn() {
        return isbn;
    }

    public String getTitle() {
        return title;
    }

    public String getAuthor() {
        return author;
    }

    public int getPublicationYear() {
        return publicationYear;
    }

    public boolean isBorrowed() {
        return isBorrowed;
    }

    public void borrow() {
        if (isBorrowed) {
            throw new IllegalStateException("Book " + isbn + " is already borrowed");
        }
        isBorrowed = true;
    }

    public void returnBook() {
        if (!isBorrowed) {
            throw new IllegalStateException("Book " + isbn + " is not borrowed");
        }
        isBorrowed = false;
    }

    @Override
    public String toString() {
        return "Book{" +
                "isbn='" + isbn + '\'' +
                ", title='" + title + '\'' +
                ", author='" + author + '\'' +
                ", publicationYear=" + publicationYear +
                ", isBorrowed=" + isBorrowed +
                '}';
    }
}
