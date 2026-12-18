package com.example.library;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Library facade: catalogue, members, loans and reservations.
 *
 * <p>Collaborators are injected: the loan policy, the fine calculator, the notifier used for
 * reservations and reminders, and the clock that gives "today" ({@link #today()}) and the current
 * moment ({@link #now()}).
 */
public class Library {

    /** Reminders are sent from this many days before the due date. */
    public static final int REMINDER_DAYS_BEFORE_DUE = 2;

    /** Maximum number of WAITING or READY reservations a member may have, all books together. */
    public static final int MAX_ACTIVE_RESERVATIONS = 3;

    private final String name;
    private final LoanPolicy policy;
    private final FineCalculator fineCalculator;
    private final Notifier notifier;
    private final Clock clock;

    private final Map<String, Book> books = new LinkedHashMap<>();
    private final Map<String, Member> members = new LinkedHashMap<>();
    private final List<Librarian> librarians = new ArrayList<>();
    private final List<Loan> loans = new ArrayList<>();
    private final List<Reservation> reservations = new ArrayList<>();
    private int nextLoanNumber = 1;
    private int nextReservationNumber = 1;

    public Library(String name, LoanPolicy policy, FineCalculator fineCalculator, Notifier notifier, Clock clock) {
        this.name = Validation.requireText(name, "Library name");
        this.policy = Validation.requireNonNull(policy, "Loan policy");
        this.fineCalculator = Validation.requireNonNull(fineCalculator, "Fine calculator");
        this.notifier = Validation.requireNonNull(notifier, "Notifier");
        this.clock = Validation.requireNonNull(clock, "Clock");
    }

    public String getName() {
        return name;
    }

    public LoanPolicy getPolicy() {
        return policy;
    }

    /** Today's date according to the injected clock. */
    public LocalDate today() {
        return LocalDate.now(clock);
    }

    /**
     * The current moment according to the injected clock, in the clock's zone.
     *
     * @return {@code LocalDateTime.now(clock)}
     */
    public LocalDateTime now() {
        return LocalDateTime.now(clock);
    }

    // ---- catalogue and members ----

    /** @throws IllegalArgumentException if the book is null or its ISBN is already in the catalogue */
    public void addBook(Book book) {
        Validation.requireNonNull(book, "Book");
        if (books.containsKey(book.getIsbn())) {
            throw new IllegalArgumentException("A book with ISBN " + book.getIsbn() + " is already in the catalogue");
        }
        books.put(book.getIsbn(), book);
    }

    /** @throws IllegalArgumentException if the member is null or its id is already registered */
    public void registerMember(Member member) {
        Validation.requireNonNull(member, "Member");
        if (members.containsKey(member.getId())) {
            throw new IllegalArgumentException("A member with id " + member.getId() + " is already registered");
        }
        members.put(member.getId(), member);
    }

    public Optional<Book> findBook(String isbn) {
        return Optional.ofNullable(books.get(isbn));
    }

    public Optional<Member> findMember(String memberId) {
        return Optional.ofNullable(members.get(memberId));
    }

    public List<Book> getBooks() {
        return List.copyOf(books.values());
    }

    public List<Member> getMembers() {
        return List.copyOf(members.values());
    }

    public List<Librarian> getLibrarians() {
        return Collections.unmodifiableList(librarians);
    }

    /** All loans, active or closed, in creation order. */
    public List<Loan> getLoans() {
        return Collections.unmodifiableList(loans);
    }

    public List<Loan> getActiveLoans() {
        return loans.stream().filter(loan -> loan.getStatus() == LoanStatus.ACTIVE).toList();
    }

    /** All reservations, in creation order (which is also the waiting-list order). */
    public List<Reservation> getReservations() {
        return Collections.unmodifiableList(reservations);
    }

    /**
     * Finds a reservation of this library by its id.
     *
     * @param reservationId the reservation id, for example {@code R1}
     * @return the reservation, or empty if the id is null or unknown
     */
    public Optional<Reservation> findReservation(String reservationId) {
        if (reservationId == null) {
            return Optional.empty();
        }
        return reservations.stream().filter(r -> r.getId().equals(reservationId)).findFirst();
    }

    /** Books matching every filter of the criteria, in catalogue order. */
    public List<Book> search(SearchCriteria criteria) {
        Validation.requireNonNull(criteria, "Search criteria");
        return books.values().stream().filter(criteria::matches).toList();
    }

    // ---- loans ----

    /**
     * Lends a copy of the book to the member, due {@code loanDays} after today.
     * Expired reservations are processed first (see {@link #expireReservations()}). A copy set aside
     * for this member by a READY reservation is used first, and that reservation becomes COLLECTED.
     *
     * @throws IllegalArgumentException if the ISBN or the member is unknown
     * @throws IllegalStateException    if the member has unpaid fines, has reached their loan limit,
     *                                  or no copy is available to them
     */
    public Loan borrow(String isbn, String memberId) {
        Book book = requireBook(isbn);
        Member member = requireMember(memberId);
        expireReservations();
        if (member.unpaidFines().signum() > 0) {
            throw new IllegalStateException(member.getName() + " has unpaid fines: " + member.unpaidFines());
        }
        if (!policy.canBorrow(member)) {
            throw new IllegalStateException(member.getName() + " has reached the loan limit of "
                    + Math.min(policy.getMaxLoans(), member.maxLoans()) + " books");
        }
        Optional<Reservation> ready = readyReservationOf(member, book);
        BookCopy copy = ready.map(r -> r.getFulfilledBy().orElseThrow())
                .or(() -> book.getCopies().stream().filter(c -> c.getStatus() == CopyStatus.AVAILABLE).findFirst())
                .orElseThrow(() -> new IllegalStateException("No copy of " + isbn + " is available; reserve it instead"));
        if (ready.isPresent()) {
            copy.releaseReservation();
        }
        Loan loan = new Loan("L" + nextLoanNumber++, copy, member, today(), policy);
        loans.add(loan);
        ready.ifPresent(Reservation::markCollected);
        return loan;
    }

    /**
     * Records the return of a copy today. A late return creates a fine. The copy then goes to
     * the oldest WAITING reservation of the book, if any, whose member is notified.
     * Expired reservations are processed first (see {@link #expireReservations()}).
     *
     * @return the closed loan
     * @throws IllegalArgumentException if no copy has this id
     * @throws IllegalStateException    if the copy is not on loan
     */
    public Loan giveBack(String copyId) {
        BookCopy copy = requireCopy(copyId);
        expireReservations();
        Loan loan = requireActiveLoan(copy);
        loan.close(today(), fineCalculator);
        copyBecameAvailable(copy);
        return loan;
    }

    /**
     * Renews the loan of a copy today, unless someone is waiting for the book (a WAITING reservation;
     * READY reservations do not block). Expired reservations are processed first
     * (see {@link #expireReservations()}).
     *
     * @return the renewed loan
     * @throws IllegalArgumentException if no copy has this id
     * @throws IllegalStateException    if the copy is not on loan, the book has a WAITING reservation,
     *                                  or the loan itself refuses (overdue, or no renewal left)
     */
    public Loan renew(String copyId) {
        BookCopy copy = requireCopy(copyId);
        expireReservations();
        Loan loan = requireActiveLoan(copy);
        if (reservations.stream().anyMatch(r -> r.isActive() && r.getBook() == copy.getBook())) {
            throw new IllegalStateException("Book " + copy.getBook().getIsbn()
                    + " is reserved by another member; the loan cannot be renewed");
        }
        loan.renew(today());
        return loan;
    }

    /**
     * Sends a reminder for every active loan that is overdue or due within
     * {@link #REMINDER_DAYS_BEFORE_DUE} days.
     *
     * @return the number of reminders sent
     */
    public int sendReminders() {
        LocalDate today = today();
        List<Loan> due = getActiveLoans().stream()
                .filter(loan -> !today.isBefore(loan.getDueDate().minusDays(REMINDER_DAYS_BEFORE_DUE)))
                .toList();
        due.forEach(loan -> loan.sendReminder(today, notifier));
        return due.size();
    }

    // ---- reservations ----

    /**
     * Puts the member on the waiting list of a book that has no available copy.
     * Expired reservations are processed first (see {@link #expireReservations()}).
     *
     * @throws IllegalArgumentException if the ISBN or the member is unknown
     * @throws IllegalStateException    if a copy is available, or the member already holds the book,
     *                                  already waits for it, already has a copy set aside, or already has
     *                                  {@link #MAX_ACTIVE_RESERVATIONS} WAITING or READY reservations
     */
    public Reservation reserve(String isbn, String memberId) {
        Book book = requireBook(isbn);
        Member member = requireMember(memberId);
        expireReservations();
        if (book.availableCopies() > 0) {
            throw new IllegalStateException("A copy of " + isbn + " is available; borrow it instead");
        }
        if (member.getBorrowedBooks().contains(book)) {
            throw new IllegalStateException(member.getName() + " already holds a copy of " + isbn);
        }
        boolean alreadyWaiting = reservations.stream()
                .anyMatch(r -> r.isActive() && r.getMember() == member && r.getBook() == book);
        if (alreadyWaiting || readyReservationOf(member, book).isPresent()) {
            throw new IllegalStateException(member.getName() + " has already reserved " + isbn);
        }
        long activeReservations = reservations.stream()
                .filter(r -> r.getMember() == member)
                .filter(r -> r.getStatus() == ReservationStatus.WAITING || r.getStatus() == ReservationStatus.READY)
                .count();
        if (activeReservations >= MAX_ACTIVE_RESERVATIONS) {
            throw new IllegalStateException(member.getName() + " has reached the limit of "
                    + MAX_ACTIVE_RESERVATIONS + " active reservations");
        }
        Reservation reservation = new Reservation("R" + nextReservationNumber++, member, book, today(), notifier);
        reservations.add(reservation);
        return reservation;
    }

    /**
     * Cancels a WAITING or READY reservation on behalf of its member. The member who cancels is not
     * notified. Expired reservations are processed first (see {@link #expireReservations()}), after the
     * argument checks. If a copy was set aside and is still RESERVED, it goes to the oldest WAITING
     * reservation of the book (pickup deadline starting now, member notified), or becomes available.
     * A copy that is no longer RESERVED (for example lost) is left unchanged.
     *
     * @param reservationId id of the reservation to cancel
     * @param memberId      id of the member who holds the reservation
     * @return the cancelled reservation
     * @throws IllegalArgumentException if the reservation id is blank or unknown, the member is unknown,
     *                                  or the reservation belongs to another member
     * @throws IllegalStateException    if the reservation is COLLECTED, CANCELLED or EXPIRED
     *                                  (including when it expired at the start of this call)
     */
    public Reservation cancelReservation(String reservationId, String memberId) {
        Validation.requireText(reservationId, "Reservation id");
        Reservation reservation = findReservation(reservationId)
                .orElseThrow(() -> new IllegalArgumentException("No reservation found with id " + reservationId));
        Member member = requireMember(memberId);
        if (reservation.getMember() != member) {
            throw new IllegalArgumentException("Reservation " + reservationId + " does not belong to member " + memberId);
        }
        expireReservations();
        boolean wasReady = reservation.getStatus() == ReservationStatus.READY;
        reservation.cancel();
        if (wasReady) {
            releaseSetAsideCopy(reservation, now());
        }
        return reservation;
    }

    /**
     * Expires every READY reservation whose pickup deadline is strictly before {@link #now()},
     * in creation order. Each member concerned is notified. A copy that is still set aside is released
     * and goes to the next WAITING reservation of its book, whose pickup deadline starts now; with nobody
     * waiting, it stays available. A copy that is no longer RESERVED (for example lost) is left unchanged.
     *
     * <p>{@link #borrow}, {@link #reserve}, {@link #giveBack}, {@link #renew} and
     * {@link #cancelReservation} call this method first.
     *
     * @return the number of reservations that expired
     */
    public int expireReservations() {
        LocalDateTime now = now();
        List<Reservation> expired = reservations.stream().filter(r -> r.isExpiredAt(now)).toList();
        for (Reservation reservation : expired) {
            reservation.expire(now);
            releaseSetAsideCopy(reservation, now);
        }
        return expired.size();
    }

    /**
     * Releases the copy set aside for a reservation that has just ended (expired or cancelled while READY)
     * and gives it to the oldest WAITING reservation of its book, as of {@code now}. Does nothing if the
     * copy is no longer RESERVED (for example lost) or is held by another READY reservation.
     */
    private void releaseSetAsideCopy(Reservation reservation, LocalDateTime now) {
        BookCopy copy = reservation.getFulfilledBy().orElseThrow();
        boolean heldByAnother = reservations.stream()
                .anyMatch(r -> r.getStatus() == ReservationStatus.READY && r.getFulfilledBy().orElse(null) == copy);
        if (copy.getStatus() == CopyStatus.RESERVED && !heldByAnother) {
            copy.releaseReservation();
            copyBecameAvailable(copy, now);
        }
    }

    // ---- used by Librarian ----

    void addLibrarian(Librarian librarian) {
        librarians.add(librarian);
    }

    void requireInCatalogue(Book book) {
        Validation.requireNonNull(book, "Book");
        if (books.get(book.getIsbn()) != book) {
            throw new IllegalArgumentException("Book " + book.getIsbn() + " is not in the catalogue of " + name);
        }
    }

    boolean ownsFine(Fine fine) {
        return loans.stream().anyMatch(loan -> loan.getFine().orElse(null) == fine);
    }

    /** True if a copy of any book in the catalogue already has this id. */
    boolean hasCopyId(String copyId) {
        return books.values().stream()
                .flatMap(book -> book.getCopies().stream())
                .anyMatch(copy -> copy.getCopyId().equals(copyId));
    }

    /**
     * @throws IllegalArgumentException if no copy, or more than one, has this id
     */
    BookCopy requireCopy(String copyId) {
        Validation.requireText(copyId, "Copy id");
        List<BookCopy> found = books.values().stream()
                .flatMap(book -> book.getCopies().stream())
                .filter(copy -> copy.getCopyId().equals(copyId))
                .toList();
        if (found.size() != 1) {
            throw new IllegalArgumentException(found.isEmpty()
                    ? "No copy found with id " + copyId
                    : "Several copies have id " + copyId);
        }
        return found.get(0);
    }

    /** Gives an available copy to the oldest WAITING reservation of its book, if any, as of {@link #now()}. */
    void copyBecameAvailable(BookCopy copy) {
        copyBecameAvailable(copy, now());
    }

    private void copyBecameAvailable(BookCopy copy, LocalDateTime now) {
        if (copy.getStatus() != CopyStatus.AVAILABLE) {
            return;
        }
        reservations.stream()
                .filter(r -> r.isActive() && r.getBook() == copy.getBook())
                .findFirst()
                .ifPresent(r -> r.fulfill(copy, now));
    }

    // ---- helpers ----

    private Book requireBook(String isbn) {
        return findBook(isbn).orElseThrow(() -> new IllegalArgumentException("No book found with ISBN " + isbn));
    }

    private Member requireMember(String memberId) {
        return findMember(memberId).orElseThrow(() -> new IllegalArgumentException("No member found with id " + memberId));
    }

    private Loan requireActiveLoan(BookCopy copy) {
        return loans.stream()
                .filter(l -> l.getStatus() == LoanStatus.ACTIVE && l.getCopy() == copy)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Copy " + copy.getCopyId() + " is not on loan"));
    }

    /**
     * The READY reservation of the member for the book, whose copy is still set aside for them.
     * COLLECTED and EXPIRED reservations give no right to a copy.
     */
    private Optional<Reservation> readyReservationOf(Member member, Book book) {
        return reservations.stream()
                .filter(r -> r.getStatus() == ReservationStatus.READY && r.getMember() == member && r.getBook() == book)
                .filter(r -> r.getFulfilledBy().orElseThrow().getStatus() == CopyStatus.RESERVED)
                .findFirst();
    }
}
