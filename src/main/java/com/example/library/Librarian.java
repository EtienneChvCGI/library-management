package com.example.library;

import java.math.BigDecimal;

/** Works in one library: adds and removes copies, and collects fines. */
public class Librarian {

    private final String id;
    private final String name;
    private final Library library;
    private BigDecimal collectedFines = Money.ZERO;

    /** Creates the librarian and adds them to the library's staff. */
    public Librarian(String id, String name, Library library) {
        this.id = Validation.requireText(id, "Librarian id");
        this.name = Validation.requireText(name, "Librarian name");
        this.library = Validation.requireNonNull(library, "Library");
        library.addLibrarian(this);
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public Library getLibrary() {
        return library;
    }

    /** Total amount of the fines this librarian has collected. */
    public BigDecimal getCollectedFines() {
        return collectedFines;
    }

    /**
     * Adds a new copy, with a generated id {@code <isbn>-<n>}, to a book of the catalogue.
     * If someone is waiting for the book, the new copy is set aside for them.
     *
     * @throws IllegalArgumentException if the book is not in this librarian's library
     */
    public BookCopy addCopy(Book book) {
        library.requireInCatalogue(book);
        int n = book.getCopies().size() + 1;
        while (copyIdTaken(book, book.getIsbn() + "-" + n)) {
            n++;
        }
        BookCopy copy = book.addCopy(book.getIsbn() + "-" + n);
        library.copyBecameAvailable(copy);
        return copy;
    }

    /**
     * Removes a copy from its book. Only an available or lost copy can be removed.
     *
     * @throws IllegalArgumentException if no copy has this id
     * @throws IllegalStateException    if the copy is borrowed or reserved
     */
    public void removeCopy(String copyId) {
        BookCopy copy = library.requireCopy(copyId);
        if (copy.getStatus() == CopyStatus.BORROWED || copy.getStatus() == CopyStatus.RESERVED) {
            throw new IllegalStateException("Copy " + copyId + " is " + copy.getStatus() + " and cannot be removed");
        }
        copy.getBook().removeCopy(copy);
    }

    /**
     * Collects a fine of this library: marks it paid and adds it to the collected total.
     *
     * @throws IllegalArgumentException if the fine is null or not from this library
     * @throws IllegalStateException    if the fine is already paid
     */
    public void collectFine(Fine fine) {
        Validation.requireNonNull(fine, "Fine");
        if (!library.ownsFine(fine)) {
            throw new IllegalArgumentException("Fine " + fine.getId() + " was not issued by " + library.getName());
        }
        fine.pay();
        collectedFines = collectedFines.add(fine.getAmount());
    }

    private static boolean copyIdTaken(Book book, String copyId) {
        return book.getCopies().stream().anyMatch(copy -> copy.getCopyId().equals(copyId));
    }

    @Override
    public String toString() {
        return "Librarian{id='" + id + "', name='" + name + "', library='" + library.getName() + "'}";
    }
}
