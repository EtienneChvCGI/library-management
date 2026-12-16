package com.example.library;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

public abstract class Member {

    private final String id;
    private final String name;
    private final String email;
    private final MembershipType type;
    private final List<Book> borrowedBooks = new ArrayList<>();
    private final List<Loan> loans = new ArrayList<>();

    /** The type is fixed by each subclass, so it always matches the concrete class. */
    protected Member(String id, String name, String email, MembershipType type) {
        this.id = Validation.requireText(id, "Member id");
        this.name = Validation.requireText(name, "Member name");
        this.email = requireEmail(email);
        this.type = type;
    }

    /** Maximum number of books this member may hold at the same time. */
    public abstract int maxLoans();

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getEmail() {
        return email;
    }

    public MembershipType getType() {
        return type;
    }

    public List<Book> getBorrowedBooks() {
        return Collections.unmodifiableList(borrowedBooks);
    }

    /** All loans of this member, active or closed, in creation order. */
    public List<Loan> getLoans() {
        return Collections.unmodifiableList(loans);
    }

    /** Sum of the fines of this member's loans that are not paid yet. */
    public BigDecimal unpaidFines() {
        return loans.stream()
                .map(Loan::getFine)
                .flatMap(Optional::stream)
                .filter(fine -> !fine.isPaid())
                .map(Fine::getAmount)
                .reduce(Money.ZERO, BigDecimal::add);
    }

    void addLoan(Loan loan) {
        loans.add(loan);
    }

    void addBorrowedBook(Book book) {
        borrowedBooks.add(book);
    }

    void removeBorrowedBook(Book book) {
        if (!borrowedBooks.remove(book)) {
            throw new IllegalStateException(name + " has not borrowed book " + book.getIsbn());
        }
    }

    private static String requireEmail(String email) {
        Validation.requireText(email, "Member email");
        if (!email.contains("@")) {
            throw new IllegalArgumentException("Member email must contain '@': " + email);
        }
        return email;
    }

    @Override
    public String toString() {
        return getClass().getSimpleName() + "{" +
                "name='" + name + '\'' +
                ", borrowedBooks=" + borrowedBooks.stream().map(Book::getTitle).toList() +
                '}';
    }
}
