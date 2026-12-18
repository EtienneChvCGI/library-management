package com.example.library;

import java.time.Clock;
import java.time.LocalDate;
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
 * reservations and reminders, and the clock that gives "today".
 */
public class Library {

    /** Reminders are sent from this many days before the due date. */
    public static final int REMINDER_DAYS_BEFORE_DUE = 3;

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

    /** Books matching every filter of the criteria, in catalogue order. */
    public List<Book> search(SearchCriteria criteria) {
        Validation.requireNonNull(criteria, "Search criteria");
        return books.values().stream().filter(criteria::matches).toList();
    }

    // ---- loans ----

    /**
     * Lends a copy of the book to the member, due {@code loanDays} after today.
     * A copy set aside for this member by a fulfilled reservation is used first.
     *
     * @throws IllegalArgumentException if the ISBN or the member is unknown
     * @throws IllegalStateException    if the member has unpaid fines, has reached their loan limit,
     *                                  or no copy is available to them
     */
    public Loan borrow(String isbn, String memberId) {
        Book book = requireBook(isbn);
        Member member = requireMember(memberId);
        if (member.unpaidFines().signum() > 0) {
            throw new IllegalStateException(member.getName() + " has unpaid fines: " + member.unpaidFines());
        }
        if (!policy.canBorrow(member)) {
            throw new IllegalStateException(member.getName() + " has reached the loan limit of "
                    + Math.min(policy.getMaxLoans(), member.maxLoans()) + " books");
        }
        BookCopy copy = copySetAsideFor(member, book)
                .or(() -> book.getCopies().stream().filter(c -> c.getStatus() == CopyStatus.AVAILABLE).findFirst())
                .orElseThrow(() -> new IllegalStateException("No copy of " + isbn + " is available; reserve it instead"));
        if (copy.getStatus() == CopyStatus.RESERVED) {
            copy.releaseReservation();
        }
        Loan loan = new Loan("L" + nextLoanNumber++, copy, member, today(), policy);
        loans.add(loan);
        return loan;
    }

    /**
     * Records the return of a copy today. A late return creates a fine. The copy then goes to
     * the oldest active reservation of the book, if any, whose member is notified.
     *
     * @return the closed loan
     * @throws IllegalArgumentException if no copy has this id
     * @throws IllegalStateException    if the copy is not on loan
     */
    public Loan giveBack(String copyId) {
        BookCopy copy = requireCopy(copyId);
        Loan loan = requireActiveLoan(copy);
        loan.close(today(), fineCalculator);
        copyBecameAvailable(copy);
        return loan;
    }

    /**
     * Renews the loan of a copy today, unless someone is waiting for the book.
     *
     * @return the renewed loan
     * @throws IllegalArgumentException if no copy has this id
     * @throws IllegalStateException    if the copy is not on loan, the book has an active reservation,
     *                                  or the loan itself refuses (overdue, or no renewal left)
     */
    public Loan renew(String copyId) {
        BookCopy copy = requireCopy(copyId);
        Loan loan = requireActiveLoan(copy);
        if (reservations.stream().anyMatch(r -> r.isActive() && r.getBook() == copy.getBook())) {
            throw new IllegalStateException("Book " + copy.getBook().getIsbn()
                    + " is reserved by another member; the loan cannot be renewed");
        }
        loan.renew(today());
        return loan;
    }

    /**
     * Sends one message for every active loan that is overdue or due within
     * {@link #REMINDER_DAYS_BEFORE_DUE} days: a reminder, or an overdue notice stating the fine
     * already due today (computed by the injected fine calculator). Loans whose copy is
     * {@link CopyStatus#LOST} are skipped. No fine is created and no loan is changed.
     *
     * @return the number of messages sent
     */
    public int sendReminders() {
        LocalDate today = today();
        List<Loan> due = getActiveLoans().stream()
                .filter(loan -> loan.getCopy().getStatus() != CopyStatus.LOST)
                .filter(loan -> !today.isBefore(loan.getDueDate().minusDays(REMINDER_DAYS_BEFORE_DUE)))
                .toList();
        due.forEach(loan -> loan.sendReminder(today, notifier, fineCalculator));
        return due.size();
    }

    // ---- reservations ----

    /**
     * Puts the member on the waiting list of a book that has no available copy.
     *
     * @throws IllegalArgumentException if the ISBN or the member is unknown
     * @throws IllegalStateException    if a copy is available, or the member already holds the book,
     *                                  already waits for it, or already has a copy set aside
     */
    public Reservation reserve(String isbn, String memberId) {
        Book book = requireBook(isbn);
        Member member = requireMember(memberId);
        if (book.availableCopies() > 0) {
            throw new IllegalStateException("A copy of " + isbn + " is available; borrow it instead");
        }
        if (member.getBorrowedBooks().contains(book)) {
            throw new IllegalStateException(member.getName() + " already holds a copy of " + isbn);
        }
        boolean alreadyWaiting = reservations.stream()
                .anyMatch(r -> r.isActive() && r.getMember() == member && r.getBook() == book);
        if (alreadyWaiting || copySetAsideFor(member, book).isPresent()) {
            throw new IllegalStateException(member.getName() + " has already reserved " + isbn);
        }
        Reservation reservation = new Reservation("R" + nextReservationNumber++, member, book, today(), notifier);
        reservations.add(reservation);
        return reservation;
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

    /** Gives an available copy to the oldest active reservation of its book, if any. */
    void copyBecameAvailable(BookCopy copy) {
        if (copy.getStatus() != CopyStatus.AVAILABLE) {
            return;
        }
        reservations.stream()
                .filter(r -> r.isActive() && r.getBook() == copy.getBook())
                .findFirst()
                .ifPresent(r -> r.fulfill(copy));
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

    /** The copy of the book still set aside for the member by a fulfilled reservation. */
    private Optional<BookCopy> copySetAsideFor(Member member, Book book) {
        return reservations.stream()
                .filter(r -> r.isFulfilled() && r.getMember() == member && r.getBook() == book)
                .map(r -> r.getFulfilledBy().orElseThrow())
                .filter(copy -> copy.getStatus() == CopyStatus.RESERVED)
                .findFirst();
    }
}
