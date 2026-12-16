package com.example.library;

public class BookCopy {

    private final String copyId;
    private final Book book;
    private CopyStatus status = CopyStatus.AVAILABLE;

    BookCopy(String copyId, Book book) {
        this.copyId = Validation.requireText(copyId, "Copy id");
        this.book = Validation.requireNonNull(book, "Book");
    }

    public String getCopyId() {
        return copyId;
    }

    public Book getBook() {
        return book;
    }

    public CopyStatus getStatus() {
        return status;
    }

    public void markBorrowed() {
        if (status != CopyStatus.AVAILABLE) {
            throw new IllegalStateException("Copy " + copyId + " cannot be borrowed: it is " + status);
        }
        status = CopyStatus.BORROWED;
    }

    public void markReturned() {
        if (status != CopyStatus.BORROWED) {
            throw new IllegalStateException("Copy " + copyId + " cannot be returned: it is " + status);
        }
        status = CopyStatus.AVAILABLE;
    }

    /** Sets an available copy aside for a reservation. */
    public void markReserved() {
        if (status != CopyStatus.AVAILABLE) {
            throw new IllegalStateException("Copy " + copyId + " cannot be reserved: it is " + status);
        }
        status = CopyStatus.RESERVED;
    }

    /** Puts a reserved copy back to available, e.g. so that the reserving member can borrow it. */
    public void releaseReservation() {
        if (status != CopyStatus.RESERVED) {
            throw new IllegalStateException("Copy " + copyId + " is not reserved: it is " + status);
        }
        status = CopyStatus.AVAILABLE;
    }

    public void markLost() {
        if (status == CopyStatus.LOST) {
            throw new IllegalStateException("Copy " + copyId + " is already lost");
        }
        status = CopyStatus.LOST;
    }

    @Override
    public String toString() {
        return "BookCopy{copyId='" + copyId + "', isbn='" + book.getIsbn() + "', status=" + status + '}';
    }
}
