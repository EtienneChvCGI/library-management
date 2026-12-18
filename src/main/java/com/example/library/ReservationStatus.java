package com.example.library;

/**
 * Status of a {@link Reservation}.
 *
 * <p>Allowed transitions: {@code WAITING -> READY} (a copy is set aside),
 * {@code WAITING -> CANCELLED}, {@code READY -> COLLECTED} (the member borrowed the copy),
 * {@code READY -> EXPIRED} (the copy was not collected in time) and {@code READY -> CANCELLED}.
 * {@code COLLECTED}, {@code CANCELLED} and {@code EXPIRED} are final.
 */
public enum ReservationStatus {
    /** On the waiting list of the book; initial status. */
    WAITING,
    /** A copy is set aside for the member, waiting to be collected. */
    READY,
    /** The member borrowed the copy set aside for them. */
    COLLECTED,
    /** Cancelled by the member, while waiting or ready. */
    CANCELLED,
    /** The copy set aside was not collected before the pickup deadline. */
    EXPIRED
}
