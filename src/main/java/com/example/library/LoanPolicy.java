package com.example.library;

import java.time.LocalDate;

public class LoanPolicy {

    public static final int STANDARD_MAX_LOANS = PremiumMember.MAX_LOANS;
    public static final int STANDARD_LOAN_DAYS = 14;
    public static final int STANDARD_MAX_RENEWALS = 2;

    private final int maxLoans;
    private final int loanDays;
    private final int maxRenewals;

    public LoanPolicy(int maxLoans, int loanDays, int maxRenewals) {
        if (maxLoans < 1 || loanDays < 1 || maxRenewals < 0) {
            throw new IllegalArgumentException("Invalid loan policy: maxLoans=" + maxLoans
                    + ", loanDays=" + loanDays + ", maxRenewals=" + maxRenewals);
        }
        this.maxLoans = maxLoans;
        this.loanDays = loanDays;
        this.maxRenewals = maxRenewals;
    }

    /**
     * 14 days, 2 renewals. The global cap equals the highest member limit,
     * so each member's own {@link Member#maxLoans()} is what applies.
     */
    public static LoanPolicy standard() {
        return new LoanPolicy(STANDARD_MAX_LOANS, STANDARD_LOAN_DAYS, STANDARD_MAX_RENEWALS);
    }

    public int getMaxLoans() {
        return maxLoans;
    }

    public int getLoanDays() {
        return loanDays;
    }

    public int getMaxRenewals() {
        return maxRenewals;
    }

    /**
     * True if the member has no unpaid fine and holds fewer books than both this policy's
     * and the member's own limit.
     */
    public boolean canBorrow(Member member) {
        Validation.requireNonNull(member, "Member");
        return member.unpaidFines().signum() == 0
                && member.getBorrowedBooks().size() < Math.min(maxLoans, member.maxLoans());
    }

    public LocalDate dueDate(LocalDate from) {
        return Validation.requireNonNull(from, "Start date").plusDays(loanDays);
    }
}
