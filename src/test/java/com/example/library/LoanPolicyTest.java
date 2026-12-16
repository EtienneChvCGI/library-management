package com.example.library;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class LoanPolicyTest {

    @Test
    void standardPolicyLendsFor14DaysWithTwoRenewals() {
        LoanPolicy policy = LoanPolicy.standard();

        assertEquals(14, policy.getLoanDays());
        assertEquals(2, policy.getMaxRenewals());
        assertEquals(10, policy.getMaxLoans());
    }

    @ParameterizedTest(name = "[{index}] borrowed {0} -> due {1}")
    @CsvSource({
            "2026-01-05, 2026-01-19",
            "2026-02-20, 2026-03-06",   // across the end of February
            "2028-02-20, 2028-03-05",   // leap year
            "2026-12-25, 2027-01-08"    // across the end of the year
    })
    void dueDateIs14DaysLater(LocalDate from, LocalDate expectedDue) {
        assertEquals(expectedDue, LoanPolicy.standard().dueDate(from));
    }

    @Test
    void dueDateFromNullThrows() {
        assertThrows(IllegalArgumentException.class, () -> LoanPolicy.standard().dueDate(null));
    }

    @ParameterizedTest(name = "[{index}] maxLoans={0}, loanDays={1}, maxRenewals={2}")
    @CsvSource({
            "0,  14, 2",
            "3,  0,  2",
            "3,  14, -1"
    })
    void invalidPolicyThrows(int maxLoans, int loanDays, int maxRenewals) {
        assertThrows(IllegalArgumentException.class, () -> new LoanPolicy(maxLoans, loanDays, maxRenewals));
    }

    @ParameterizedTest(name = "[{index}] {0}: can borrow until maxLoans()")
    @EnumSource(MembershipType.class)
    void standardPolicyAppliesEachMembersOwnLimit(MembershipType type) {
        Member member = TestMembers.create(type);
        LoanPolicy policy = LoanPolicy.standard();

        for (int i = 0; i < member.maxLoans(); i++) {
            assertTrue(policy.canBorrow(member));
            member.addBorrowedBook(TestBooks.book("isbn-" + i, "Title " + i, "Author", 2000));
        }

        assertFalse(policy.canBorrow(member));
    }

    @Test
    void stricterPolicyLimitWinsOverMemberLimit() {
        Member premium = TestMembers.create(MembershipType.PREMIUM);   // 10
        LoanPolicy strict = new LoanPolicy(2, 14, 2);

        premium.addBorrowedBook(TestBooks.book("isbn-1", "T1", "Author", 2000));
        assertTrue(strict.canBorrow(premium));
        premium.addBorrowedBook(TestBooks.book("isbn-2", "T2", "Author", 2000));

        assertFalse(strict.canBorrow(premium));
    }

    @ParameterizedTest(name = "[{index}] {0}: unpaid fine blocks borrowing even below the limit")
    @EnumSource(MembershipType.class)
    void unpaidFineBlocksBorrowingUntilPaid(MembershipType type) {
        Member member = TestMembers.create(type);
        LoanPolicy policy = LoanPolicy.standard();
        BookCopy copy = TestBooks.book("isbn-1", "T1", "Author", 2000).getCopies().get(0);
        Loan loan = new Loan("L1", copy, member, LocalDate.of(2026, 1, 5), policy);
        loan.close(loan.getDueDate().plusDays(3), new StandardFineCalculator());   // fine 0.60, nothing borrowed

        assertTrue(member.getBorrowedBooks().isEmpty());
        assertFalse(policy.canBorrow(member));

        loan.getFine().orElseThrow().pay();

        assertTrue(policy.canBorrow(member));
    }

    @Test
    void canBorrowWithNullMemberThrows() {
        assertThrows(IllegalArgumentException.class, () -> LoanPolicy.standard().canBorrow(null));
    }
}
