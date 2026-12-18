package com.example.library;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;

/**
 * A member's reservation of a book.
 *
 * <p>It starts {@link ReservationStatus#WAITING WAITING}. When a copy is set aside for the member
 * ({@link #fulfill(BookCopy, LocalDateTime)}), it becomes {@link ReservationStatus#READY READY}: the copy is
 * RESERVED, the member is notified and must collect it within {@link #PICKUP_DELAY}. It then ends as
 * {@link ReservationStatus#COLLECTED COLLECTED} (borrowed) or {@link ReservationStatus#EXPIRED EXPIRED}.
 * A waiting or ready reservation can also be {@link ReservationStatus#CANCELLED CANCELLED}.
 *
 * <p>The reservation never reads a clock: the current moment is always passed by the caller.
 */
public class Reservation {

    /** Time the member has to collect a copy set aside for them. */
    public static final Duration PICKUP_DELAY = Duration.ofHours(72);

    private final String id;
    private final Member member;
    private final Book book;
    private final LocalDate createdAt;
    private final Notifier notifier;
    private ReservationStatus status = ReservationStatus.WAITING;
    private BookCopy fulfilledBy;
    private LocalDateTime readyAt;
    private LocalDateTime pickupDeadline;

    /**
     * Creates a waiting reservation.
     *
     * @param id        reservation id, not blank
     * @param member    the member who reserves
     * @param book      the reserved book
     * @param createdAt creation date
     * @param notifier  used to notify the member when a copy is set aside or the reservation expires
     * @throws IllegalArgumentException if the id is blank or any argument is null
     */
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

    /**
     * Current status of the reservation.
     *
     * @return the status, never null
     */
    public ReservationStatus getStatus() {
        return status;
    }

    /** True while the reservation is on the waiting list ({@link ReservationStatus#WAITING WAITING}). */
    public boolean isActive() {
        return status == ReservationStatus.WAITING;
    }

    /**
     * True once a copy has been set aside, even if it was later collected, the reservation expired,
     * or it was cancelled while ready.
     *
     * @return true if a copy has ever been set aside for this reservation
     */
    public boolean isFulfilled() {
        return fulfilledBy != null;
    }

    /** The copy set aside for the member, once the reservation is fulfilled. */
    public Optional<BookCopy> getFulfilledBy() {
        return Optional.ofNullable(fulfilledBy);
    }

    /**
     * Moment the copy was set aside for the member.
     *
     * @return the moment, empty while the reservation is waiting, or if it was cancelled while waiting
     */
    public Optional<LocalDateTime> getReadyAt() {
        return Optional.ofNullable(readyAt);
    }

    /**
     * Last moment at which the member can collect the copy: {@code readyAt + PICKUP_DELAY}.
     *
     * @return the deadline, empty while the reservation is waiting, or if it was cancelled while waiting
     */
    public Optional<LocalDateTime> getPickupDeadline() {
        return Optional.ofNullable(pickupDeadline);
    }

    /**
     * Tells whether the reservation is READY and {@code now} is strictly after the pickup deadline.
     * Collecting exactly at the deadline is still allowed.
     *
     * @param now the current moment
     * @return true if the copy set aside was not collected in time
     * @throws IllegalArgumentException if {@code now} is null
     */
    public boolean isExpiredAt(LocalDateTime now) {
        Validation.requireNonNull(now, "Current moment");
        return status == ReservationStatus.READY && now.isAfter(pickupDeadline);
    }

    /**
     * Cancels a WAITING or READY reservation. Does not notify anyone and leaves the copy set aside
     * untouched: prefer {@link Library#cancelReservation(String, String)}, which releases it and serves
     * the waiting list. A reservation cancelled while READY keeps its history ({@link #isFulfilled()},
     * {@link #getFulfilledBy()}, {@link #getReadyAt()} and {@link #getPickupDeadline()}).
     *
     * @throws IllegalStateException if the reservation is COLLECTED, CANCELLED or EXPIRED
     */
    public void cancel() {
        if (status != ReservationStatus.WAITING && status != ReservationStatus.READY) {
            throw new IllegalStateException("Reservation " + id + " is " + status + " and cannot be cancelled");
        }
        status = ReservationStatus.CANCELLED;
    }

    /**
     * Sets the copy aside for the member, makes the reservation READY with a pickup deadline of
     * {@code now + PICKUP_DELAY}, and notifies the member.
     *
     * @param copy an available copy of the reserved book
     * @param now  the current moment
     * @throws IllegalArgumentException if the copy or {@code now} is null, or the copy belongs to another book
     * @throws IllegalStateException    if the reservation is not WAITING or the copy is not available
     */
    public void fulfill(BookCopy copy, LocalDateTime now) {
        Validation.requireNonNull(copy, "Copy");
        Validation.requireNonNull(now, "Current moment");
        requireStatus(ReservationStatus.WAITING, "fulfilled");
        if (copy.getBook() != book) {
            throw new IllegalArgumentException("Copy " + copy.getCopyId() + " is not a copy of book " + book.getIsbn());
        }
        copy.markReserved();
        fulfilledBy = copy;
        readyAt = now;
        pickupDeadline = now.plus(PICKUP_DELAY);
        status = ReservationStatus.READY;
        notifier.send(member, "Votre réservation de « " + book.getTitle() + " » est disponible (exemplaire "
                + copy.getCopyId() + "), à retirer avant le " + pickupDeadline + ".");
    }

    /**
     * Ends a READY reservation whose pickup deadline has passed and notifies the member.
     * The copy set aside is left untouched: the library releases it and serves the waiting list.
     *
     * @param now the current moment
     * @throws IllegalArgumentException if {@code now} is null
     * @throws IllegalStateException    if the reservation is not READY, or {@code now} is not after the deadline
     */
    public void expire(LocalDateTime now) {
        Validation.requireNonNull(now, "Current moment");
        requireStatus(ReservationStatus.READY, "expired");
        if (!now.isAfter(pickupDeadline)) {
            throw new IllegalStateException("Reservation " + id + " can still be collected until " + pickupDeadline);
        }
        status = ReservationStatus.EXPIRED;
        notifier.send(member, "Votre réservation de « " + book.getTitle() + " » a expiré : l'exemplaire "
                + fulfilledBy.getCopyId() + " n'a pas été retiré avant le " + pickupDeadline + ".");
    }

    /**
     * Records that the member borrowed the copy set aside for them.
     *
     * @throws IllegalStateException if the reservation is not READY
     */
    void markCollected() {
        requireStatus(ReservationStatus.READY, "collected");
        status = ReservationStatus.COLLECTED;
    }

    private void requireStatus(ReservationStatus expected, String action) {
        if (status != expected) {
            throw new IllegalStateException("Reservation " + id + " is " + status + " and cannot be " + action);
        }
    }

    @Override
    public String toString() {
        return "Reservation{id='" + id + "', member='" + member.getName() + "', isbn='" + book.getIsbn()
                + "', createdAt=" + createdAt + ", status=" + status
                + ", fulfilledBy=" + (fulfilledBy == null ? null : fulfilledBy.getCopyId()) + '}';
    }
}
