package com.example.library;

import java.time.LocalDate;
import java.util.Optional;

/**
 * A member's reservation of a book. It is active until it is cancelled or fulfilled.
 * When it is fulfilled, the copy is set aside (RESERVED) and the member is notified.
 */
public class Reservation {

    private final String id;
    private final Member member;
    private final Book book;
    private final LocalDate createdAt;
    private final Notifier notifier;
    private boolean active = true;
    private BookCopy fulfilledBy;

    public Reservation(String id, Member member, Book book, LocalDate createdAt, Notifier notifier) {
        this.id = Validation.requireText(id, "Reservation id");
        this.member = Validation.requireNonNull(member, "Member");
        this.book = Validation.requireNonNull(book, "Book");
        this.createdAt = Validation.requireNonNull(createdAt, "Creation date");
        this.notifier = Validation.requireNonNull(notifier, "Notifier");
    }

    public String getId() {
        return id;
    }

    public Member getMember() {
        return member;
    }

    public Book getBook() {
        return book;
    }

    public LocalDate getCreatedAt() {
        return createdAt;
    }

    public boolean isActive() {
        return active;
    }

    public boolean isFulfilled() {
        return fulfilledBy != null;
    }

    /** The copy set aside for the member, once the reservation is fulfilled. */
    public Optional<BookCopy> getFulfilledBy() {
        return Optional.ofNullable(fulfilledBy);
    }

    /**
     * @throws IllegalStateException if the reservation is no longer active
     */
    public void cancel() {
        requireActive("cancelled");
        active = false;
    }

    /**
     * Sets the copy aside for the member, ends the reservation and notifies the member.
     *
     * @throws IllegalArgumentException if the copy is null or belongs to another book
     * @throws IllegalStateException    if the reservation is no longer active or the copy is not available
     */
    public void fulfill(BookCopy copy) {
        Validation.requireNonNull(copy, "Copy");
        requireActive("fulfilled");
        if (copy.getBook() != book) {
            throw new IllegalArgumentException("Copy " + copy.getCopyId() + " is not a copy of book " + book.getIsbn());
        }
        copy.markReserved();
        fulfilledBy = copy;
        active = false;
        notifier.send(member, "Votre réservation de « " + book.getTitle() + " » est disponible (exemplaire "
                + copy.getCopyId() + ").");
    }

    private void requireActive(String action) {
        if (!active) {
            throw new IllegalStateException("Reservation " + id + " is no longer active and cannot be " + action);
        }
    }

    @Override
    public String toString() {
        return "Reservation{id='" + id + "', member='" + member.getName() + "', isbn='" + book.getIsbn()
                + "', createdAt=" + createdAt + ", active=" + active
                + ", fulfilledBy=" + (fulfilledBy == null ? null : fulfilledBy.getCopyId()) + '}';
    }
}
