package com.example.library;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class LoanTest {

    private static final LocalDate BORROWED_AT = LocalDate.of(2026, 1, 5);
    private static final LocalDate DUE = LocalDate.of(2026, 1, 19);   // + 14 days

    private final LoanPolicy policy = LoanPolicy.standard();
    private final FineCalculator calculator = new StandardFineCalculator();

    private Member alice;
    private BookCopy copy;
    private Loan loan;

    @BeforeEach
    void setUp() {
        alice = new RegularMember("M1", "Alice", "alice@example.com");
        copy = TestBooks.book("978-0134685991", "Effective Java", "Joshua Bloch", 2018).getCopies().get(0);
        loan = new Loan("L1", copy, alice, BORROWED_AT, policy);
    }

    // ---- creation ----

    @Test
    void newLoanIsActiveAndDueIn14Days() {
        assertEquals("L1", loan.getId());
        assertSame(copy, loan.getCopy());
        assertSame(alice, loan.getMember());
        assertEquals(BORROWED_AT, loan.getBorrowedAt());
        assertEquals(DUE, loan.getDueDate());
        assertNull(loan.getReturnedAt());
        assertEquals(LoanStatus.ACTIVE, loan.getStatus());
        assertEquals(0, loan.getRenewals());
        assertTrue(loan.getFine().isEmpty());
        assertEquals(CopyStatus.BORROWED, copy.getStatus());
    }

    @Test
    void loanIsRecordedOnTheMemberAndClosingRemovesTheBookOnly() {
        assertEquals(List.of(loan), alice.getLoans());
        assertEquals(List.of(copy.getBook()), alice.getBorrowedBooks());

        loan.close(DUE, calculator);

        assertEquals(List.of(loan), alice.getLoans(), "a closed loan stays in the member's history");
        assertTrue(alice.getBorrowedBooks().isEmpty());
        assertThrows(UnsupportedOperationException.class, () -> alice.getLoans().clear());
    }

    @Test
    void loanOnUnavailableCopyThrows() {
        assertThrows(IllegalStateException.class,
                () -> new Loan("L2", copy, TestMembers.create(MembershipType.STUDENT), BORROWED_AT, policy));
    }

    @Test
    void invalidArgumentsThrowAndLeaveCopyAvailable() {
        BookCopy free = TestBooks.book("978-0132350884", "Clean Code", "Robert C. Martin", 2008).getCopies().get(0);

        assertThrows(IllegalArgumentException.class, () -> new Loan(" ", free, alice, BORROWED_AT, policy));
        assertThrows(IllegalArgumentException.class, () -> new Loan("L2", null, alice, BORROWED_AT, policy));
        assertThrows(IllegalArgumentException.class, () -> new Loan("L2", free, null, BORROWED_AT, policy));
        assertThrows(IllegalArgumentException.class, () -> new Loan("L2", free, alice, null, policy));
        assertThrows(IllegalArgumentException.class, () -> new Loan("L2", free, alice, BORROWED_AT, null));
        assertEquals(CopyStatus.AVAILABLE, free.getStatus());
    }

    // ---- renewals ----

    @Test
    void renewalsAreAllowedTwiceThenRefused() {
        loan.renew(BORROWED_AT.plusDays(10));
        assertEquals(LocalDate.of(2026, 2, 2), loan.getDueDate());
        assertEquals(1, loan.getRenewals());

        loan.renew(BORROWED_AT.plusDays(20));
        assertEquals(LocalDate.of(2026, 2, 16), loan.getDueDate());
        assertEquals(2, loan.getRenewals());

        assertThrows(IllegalStateException.class, () -> loan.renew(BORROWED_AT.plusDays(30)));
        assertEquals(LocalDate.of(2026, 2, 16), loan.getDueDate());
        assertEquals(2, loan.getRenewals());
    }

    @ParameterizedTest(name = "[{index}] renew on {0}: allowed={1}")
    @CsvSource({
            "2026-01-05, true",    // day of borrowing
            "2026-01-19, true",    // due date itself
            "2026-01-20, false",   // overdue
            "2026-03-01, false"
    })
    void renewIsRefusedWhenOverdue(LocalDate today, boolean allowed) {
        if (allowed) {
            loan.renew(today);
            assertEquals(DUE.plusDays(14), loan.getDueDate());
        } else {
            assertThrows(IllegalStateException.class, () -> loan.renew(today));
            assertEquals(DUE, loan.getDueDate());
            assertEquals(0, loan.getRenewals());
        }
    }

    @Test
    void renewClosedLoanThrows() {
        loan.close(DUE, calculator);

        assertThrows(IllegalStateException.class, () -> loan.renew(DUE));
    }

    // ---- overdue ----

    @ParameterizedTest(name = "[{index}] on {0}: overdue={1}")
    @CsvSource({
            "2026-01-05, false",
            "2026-01-19, false",
            "2026-01-20, true",
            "2026-03-01, true"
    })
    void isOverdueComparesDueDateWithGivenDate(LocalDate date, boolean expected) {
        assertEquals(expected, loan.isOverdue(date));
    }

    @Test
    void closedLoanIsNeverOverdue() {
        loan.close(DUE.plusDays(10), calculator);

        assertFalse(loan.isOverdue(LocalDate.of(2026, 3, 1)));
    }

    // ---- closing and fines ----

    @Test
    void closeOnTimeReturnsCopyWithoutFine() {
        loan.close(DUE, calculator);

        assertEquals(LoanStatus.RETURNED, loan.getStatus());
        assertEquals(DUE, loan.getReturnedAt());
        assertEquals(CopyStatus.AVAILABLE, copy.getStatus());
        assertTrue(loan.getFine().isEmpty());
    }

    @ParameterizedTest(name = "[{index}] returned {0} days late -> fine {1}")
    @CsvSource({
            "1,   0.20",
            "3,   0.60",
            "10,  2.00",
            "100, 10.00"
    })
    void lateCloseGeneratesUnpaidFine(int daysLate, BigDecimal expectedFine) {
        loan.close(DUE.plusDays(daysLate), calculator);

        Fine fine = loan.getFine().orElseThrow();
        assertEquals(expectedFine, fine.getAmount());
        assertFalse(fine.isPaid());
        assertEquals(LoanStatus.RETURNED, loan.getStatus());
        assertEquals(CopyStatus.AVAILABLE, copy.getStatus());
    }

    @ParameterizedTest(name = "[{index}] close {0}")
    @EnumSource(LateReturn.class)
    void closeCreatesFineOnlyWhenLate(LateReturn scenario) {
        loan.close(DUE.plusDays(scenario.daysLate), calculator);

        assertEquals(LoanStatus.RETURNED, loan.getStatus());
        assertEquals(CopyStatus.AVAILABLE, copy.getStatus());
        if (scenario.daysLate == 0) {
            assertTrue(loan.getFine().isEmpty());                 // 0..1 fine: none when on time
        } else {
            assertEquals(scenario.expectedFine, loan.getFine().orElseThrow().getAmount());
        }
    }

    @Test
    void lateDaysAreCountedFromRenewedDueDate() {
        loan.renew(DUE);                                   // due 2026-02-02

        loan.close(LocalDate.of(2026, 2, 7), calculator);  // 5 days late

        assertEquals(new BigDecimal("1.00"), loan.getFine().orElseThrow().getAmount());
    }

    @ParameterizedTest(name = "[{index}] {0} member, 10 days late -> 2.00")
    @EnumSource(MembershipType.class)
    void fineDoesNotDependOnMembershipType(MembershipType type) {
        BookCopy other = TestBooks.book("978-0132350884", "Clean Code", "Robert C. Martin", 2008).getCopies().get(0);
        Loan memberLoan = new Loan("L9", other, TestMembers.create(type), BORROWED_AT, policy);

        memberLoan.close(DUE.plusDays(10), calculator);

        assertEquals(new BigDecimal("2.00"), memberLoan.getFine().orElseThrow().getAmount());
    }

    @Test
    void payingTheFine() {
        loan.close(DUE.plusDays(10), calculator);
        Fine fine = loan.getFine().orElseThrow();

        fine.pay();

        assertTrue(loan.getFine().orElseThrow().isPaid());
        assertThrows(IllegalStateException.class, fine::pay);
    }

    @Test
    void closeBeforeBorrowDateThrowsAndChangesNothing() {
        assertThrows(IllegalArgumentException.class, () -> loan.close(BORROWED_AT.minusDays(1), calculator));
        assertEquals(LoanStatus.ACTIVE, loan.getStatus());
        assertEquals(CopyStatus.BORROWED, copy.getStatus());
        assertNull(loan.getReturnedAt());
    }

    @Test
    void closeTwiceThrows() {
        loan.close(DUE, calculator);

        assertThrows(IllegalStateException.class, () -> loan.close(DUE, calculator));
        assertEquals(DUE, loan.getReturnedAt());
    }

    // ---- due-date reminder (Notifier injected as a parameter) ----

    @ParameterizedTest(name = "[{index}] reminder on {0}: overdue={1}")
    @CsvSource({
            "2026-01-15, false",
            "2026-01-19, false",
            "2026-01-20, true"
    })
    @SuppressWarnings("deprecation")   // the 2-argument version is kept and still tested
    void sendReminderNotifiesBorrower(LocalDate today, boolean overdue) {
        RecordingNotifier notifier = new RecordingNotifier();

        loan.sendReminder(today, notifier);

        assertEquals(1, notifier.sent.size());
        RecordingNotifier.Sent sent = notifier.sent.get(0);
        assertSame(alice, sent.member());
        assertTrue(sent.message().contains("Effective Java"));
        assertTrue(sent.message().contains(DUE.toString()));
        assertEquals(overdue, sent.message().startsWith("Retard"));
    }

    @Test
    @SuppressWarnings("deprecation")
    void sendReminderOnClosedLoanThrows() {
        RecordingNotifier notifier = new RecordingNotifier();
        loan.close(DUE, calculator);

        assertThrows(IllegalStateException.class, () -> loan.sendReminder(DUE, notifier));
        assertTrue(notifier.sent.isEmpty());
    }

    @Test
    @SuppressWarnings("deprecation")
    void sendReminderWithNullNotifierThrows() {
        assertThrows(IllegalArgumentException.class, () -> loan.sendReminder(DUE, null));
    }

    // ---- reminder with the fine already due (docs/specs/rappel-echeance.md) ----

    @ParameterizedTest(name = "[{index}] reminder on {0} -> {1}")
    @CsvSource(delimiter = '|', value = {
            "2026-01-16 | Rappel : « Effective Java » est à rendre au plus tard le 2026-01-19.",
            "2026-01-19 | Rappel : « Effective Java » est à rendre au plus tard le 2026-01-19.",
            "2026-01-20 | Retard : « Effective Java » devait être rendu le 2026-01-19. Amende due à ce jour : 0.20.",
            "2026-01-22 | Retard : « Effective Java » devait être rendu le 2026-01-19. Amende due à ce jour : 0.60.",
            "2026-03-20 | Retard : « Effective Java » devait être rendu le 2026-01-19. Amende due à ce jour : 10.00."
    })
    void sendReminderWithCalculatorSendsTheExpectedMessage(LocalDate today, String expected) {
        RecordingNotifier notifier = new RecordingNotifier();

        loan.sendReminder(today, notifier, calculator);

        assertEquals(1, notifier.sent.size());
        assertSame(alice, notifier.sent.get(0).member());
        assertEquals(expected, notifier.sent.get(0).message());
    }

    @Test
    void sendReminderWithCalculatorLeavesTheLoanUnchanged() {
        RecordingNotifier notifier = new RecordingNotifier();

        loan.sendReminder(DUE.plusDays(30), notifier, calculator);

        assertTrue(loan.getFine().isEmpty());
        assertEquals(LoanStatus.ACTIVE, loan.getStatus());
        assertEquals(DUE, loan.getDueDate());
        assertEquals(CopyStatus.BORROWED, copy.getStatus());
        assertEquals(0, alice.unpaidFines().compareTo(BigDecimal.ZERO));
    }

    @Test
    void sendReminderWithCalculatorRejectsNullArguments() {
        RecordingNotifier notifier = new RecordingNotifier();

        assertThrows(IllegalArgumentException.class, () -> loan.sendReminder(null, notifier, calculator));
        assertThrows(IllegalArgumentException.class, () -> loan.sendReminder(DUE, null, calculator));
        assertThrows(IllegalArgumentException.class, () -> loan.sendReminder(DUE, notifier, null));
        assertTrue(notifier.sent.isEmpty());
    }

    @Test
    void sendReminderWithCalculatorOnClosedLoanThrows() {
        RecordingNotifier notifier = new RecordingNotifier();
        loan.close(DUE, calculator);

        assertThrows(IllegalStateException.class, () -> loan.sendReminder(DUE.plusDays(5), notifier, calculator));
        assertTrue(notifier.sent.isEmpty());
    }

    // ---- edge cases not covered above ----

    @Test
    void renewAfterTheOriginalDueDateButBeforeTheRenewedOneIsAllowed() {
        loan.renew(DUE);                                   // due 2026-02-02

        loan.renew(DUE.plusDays(5));                       // late for the first due date only

        assertEquals(DUE.plusDays(28), loan.getDueDate());
        assertEquals(2, loan.getRenewals());
    }

    @Test
    void policyWithoutRenewalRefusesTheFirstOne() {
        BookCopy other = TestBooks.book("978-0132350884", "Clean Code", "Robert C. Martin", 2008).getCopies().get(0);
        Loan strict = new Loan("L2", other, alice, BORROWED_AT, new LoanPolicy(3, 14, 0));

        assertThrows(IllegalStateException.class, () -> strict.renew(BORROWED_AT));
        assertEquals(0, strict.getRenewals());
        assertEquals(DUE, strict.getDueDate());
    }

    @Test
    @SuppressWarnings("deprecation")
    void nullDatesThrowAndLeaveTheLoanUnchanged() {
        RecordingNotifier notifier = new RecordingNotifier();

        assertThrows(IllegalArgumentException.class, () -> loan.isOverdue(null));
        assertThrows(IllegalArgumentException.class, () -> loan.renew(null));
        assertThrows(IllegalArgumentException.class, () -> loan.sendReminder(null, notifier));
        assertEquals(DUE, loan.getDueDate());
        assertEquals(0, loan.getRenewals());
        assertTrue(notifier.sent.isEmpty());
    }

    @Test
    void closeOnTheBorrowDateIsAllowed() {
        loan.close(BORROWED_AT, calculator);

        assertEquals(LoanStatus.RETURNED, loan.getStatus());
        assertEquals(BORROWED_AT, loan.getReturnedAt());
        assertTrue(loan.getFine().isEmpty());
    }

    @Test
    void closeOnTheRenewedDueDateHasNoFine() {
        loan.renew(DUE);

        loan.close(DUE.plusDays(14), calculator);

        assertTrue(loan.getFine().isEmpty());
    }

    @ParameterizedTest(name = "[{index}] returned {0} -> calculator gets {1} days late")
    @CsvSource({
            "2026-01-05, 0",    // early: negative difference is clamped to 0
            "2026-01-19, 0",
            "2026-01-20, 1",
            "2026-02-18, 30"
    })
    void calculatorReceivesTheNumberOfDaysLateNeverNegative(LocalDate returnDate, long expectedDaysLate) {
        long[] received = {-1};
        FineCalculator recording = daysLate -> {
            received[0] = daysLate;
            return Money.ZERO;
        };

        loan.close(returnDate, recording);

        assertEquals(expectedDaysLate, received[0]);
    }

    @Test
    void lateReturnWithAZeroAmountCreatesNoFine() {
        FineCalculator free = new StandardFineCalculator(BigDecimal.ZERO, new BigDecimal("10.00"));

        loan.close(DUE.plusDays(30), free);

        assertEquals(LoanStatus.RETURNED, loan.getStatus());
        assertTrue(loan.getFine().isEmpty());
        assertEquals(Money.ZERO, alice.unpaidFines());
    }

    // ---- progressive fine (docs/specs/amende-progressive.md, criterion 7) ----

    @Test
    void closeEightDaysLateWithProgressiveCalculatorCreatesAFineOf190() {
        loan.close(DUE.plusDays(8), new ProgressiveFineCalculator());

        Fine fine = loan.getFine().orElseThrow();
        assertEquals(new BigDecimal("1.90"), fine.getAmount());
        assertFalse(fine.isPaid());
        assertEquals(new BigDecimal("1.90"), alice.unpaidFines());
        assertEquals(LoanStatus.RETURNED, loan.getStatus());
    }

    @Test
    void closeOnTheDueDateWithProgressiveCalculatorCreatesNoFine() {
        loan.close(DUE, new ProgressiveFineCalculator());

        assertEquals(LoanStatus.RETURNED, loan.getStatus());
        assertTrue(loan.getFine().isEmpty());
        assertEquals(Money.ZERO, alice.unpaidFines());
    }

    @Test
    void reminderWithProgressiveCalculatorStatesTheTieredFineWithoutCreatingIt() {
        RecordingNotifier notifier = new RecordingNotifier();

        loan.sendReminder(DUE.plusDays(8), notifier, new ProgressiveFineCalculator());

        assertEquals("Retard : « Effective Java » devait être rendu le 2026-01-19. Amende due à ce jour : 1.90.",
                notifier.sent.get(0).message());
        assertTrue(loan.getFine().isEmpty());
    }
}
