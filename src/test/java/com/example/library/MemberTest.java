package com.example.library;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class MemberTest {

    private static final LocalDate SUBSCRIPTION_END = LocalDate.of(2027, 12, 31);

    private Member member;
    private Book book;

    @BeforeEach
    void setUp() {
        member = new RegularMember("M1", "Alice", "alice@example.com");
        book = TestBooks.book("978-0134685991", "Effective Java", "Joshua Bloch", 2018);
    }

    /** Builds the subclass that matches the type, with valid extra fields. */
    private static Member create(MembershipType type, String id, String name, String email) {
        return switch (type) {
            case REGULAR -> new RegularMember(id, name, email);
            case STUDENT -> new StudentMember(id, name, email, "Université de Nantes");
            case PREMIUM -> new PremiumMember(id, name, email, SUBSCRIPTION_END);
        };
    }

    private static Member create(MembershipType type) {
        return create(type, "M9", "Alice", "alice@example.com");
    }

    // ---- borrowing limits ----

    @ParameterizedTest(name = "[{index}] {0} -> {1}, maxLoans={2}")
    @CsvSource({
            "REGULAR, RegularMember, 3",
            "STUDENT, StudentMember, 5",
            "PREMIUM, PremiumMember, 10"
    })
    void maxLoansIsDefinedBySubclass(MembershipType type, String className, int maxLoans) {
        Member created = create(type);

        assertEquals(type, created.getType());
        assertEquals(className, created.getClass().getSimpleName());
        assertEquals(maxLoans, created.maxLoans());
    }

    @ParameterizedTest(name = "[{index}] {0} borrows exactly maxLoans() books")
    @EnumSource(MembershipType.class)
    void libraryLetsEachTypeBorrowExactlyMaxLoansBooks(MembershipType type) {
        Member borrower = create(type);
        Library library = libraryWithBooks(borrower.maxLoans() + 1, 1);
        library.registerMember(borrower);

        for (int i = 0; i < borrower.maxLoans(); i++) {
            library.borrow("isbn-" + i, borrower.getId());
        }

        assertEquals(borrower.maxLoans(), borrower.getBorrowedBooks().size());
        assertThrows(IllegalStateException.class, () -> library.borrow("isbn-" + borrower.maxLoans(), borrower.getId()));
        assertEquals(borrower.maxLoans(), borrower.getBorrowedBooks().size());
    }

    /** A library whose catalogue holds {@code count} books "isbn-0".."isbn-(count-1)", each with {@code copies} copies. */
    private static Library libraryWithBooks(int count, int copies) {
        Library library = new Library("Test", LoanPolicy.standard(), new StandardFineCalculator(),
                new RecordingNotifier(), new MutableClock(LocalDate.of(2026, 1, 5)));
        for (int i = 0; i < count; i++) {
            Book book = TestBooks.book("isbn-" + i, "Title " + i, "Author", 2000);
            for (int c = 2; c <= copies; c++) {
                book.addCopy("isbn-" + i + "-" + c);
            }
            library.addBook(book);
        }
        return library;
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @EnumSource(MembershipType.class)
    void validCreationSetsCommonFields(MembershipType type) {
        Member created = create(type);

        assertEquals("M9", created.getId());
        assertEquals("Alice", created.getName());
        assertEquals("alice@example.com", created.getEmail());
        assertEquals(type, created.getType());
        assertTrue(created.getBorrowedBooks().isEmpty());
    }

    @Test
    void subclassSpecificFieldsAreKept() {
        StudentMember student = new StudentMember("S1", "Bob", "bob@univ.fr", "Université de Nantes");
        PremiumMember premium = new PremiumMember("P1", "Carol", "carol@example.com", SUBSCRIPTION_END);

        assertEquals("Université de Nantes", student.getSchool());
        assertEquals(SUBSCRIPTION_END, premium.getSubscriptionEnd());
    }

    // ---- name validation ----

    @ParameterizedTest(name = "[{index}] {0}: name=<{1}>")
    @CsvSource({
            "REGULAR, Alice",
            "STUDENT, Jean-Pierre Dupont",
            "PREMIUM, A"
    })
    void validNameIsAccepted(MembershipType type, String name) {
        assertEquals(name, create(type, "M9", name, "x@example.com").getName());
    }

    // An empty unquoted value is null, '' is the empty string, '   ' is blank.
    @ParameterizedTest(name = "[{index}] {0}: name=<{1}>")
    @CsvSource({
            "REGULAR, ",
            "STUDENT, ''",
            "PREMIUM, '   '",
            "REGULAR, '\t'"
    })
    void blankOrNullNameThrows(MembershipType type, String name) {
        assertThrows(IllegalArgumentException.class, () -> create(type, "M9", name, "x@example.com"));
    }

    @ParameterizedTest(name = "[{index}] {0}: id=<{1}>")
    @CsvSource({
            "REGULAR, ",
            "STUDENT, ''",
            "PREMIUM, '   '"
    })
    void blankOrNullIdThrows(MembershipType type, String id) {
        assertThrows(IllegalArgumentException.class, () -> create(type, id, "Alice", "x@example.com"));
    }

    // ---- email validation ----

    @ParameterizedTest(name = "[{index}] {0}: email=<{1}>")
    @CsvSource({
            "REGULAR, alice@example.com",
            "STUDENT, jean.dupont@etu.univ-nantes.fr",
            "PREMIUM, a@b"
    })
    void validEmailIsAccepted(MembershipType type, String email) {
        assertEquals(email, create(type, "M9", "Alice", email).getEmail());
    }

    @ParameterizedTest(name = "[{index}] {0}: email=<{1}>")
    @CsvSource({
            "REGULAR, ",
            "STUDENT, ''",
            "PREMIUM, '   '"
    })
    void blankOrNullEmailThrows(MembershipType type, String email) {
        assertThrows(IllegalArgumentException.class, () -> create(type, "M9", "Alice", email));
    }

    @ParameterizedTest(name = "[{index}] {0}: email=<{1}>")
    @CsvSource({
            "REGULAR, alice.example.com",
            "STUDENT, alice",
            "PREMIUM, 'alice at example.com'"
    })
    void emailWithoutAtSignThrows(MembershipType type, String email) {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> create(type, "M9", "Alice", email));
        assertTrue(e.getMessage().contains("@"));
    }

    // ---- other subclass fields ----

    @ParameterizedTest(name = "[{index}] school=<{0}>")
    @CsvSource(value = {"NULL", "''", "'   '"}, nullValues = "NULL")
    void invalidSchoolThrows(String school) {
        assertThrows(IllegalArgumentException.class,
                () -> new StudentMember("S1", "Bob", "bob@univ.fr", school));
    }

    @Test
    void nullSubscriptionEndThrows() {
        assertThrows(IllegalArgumentException.class,
                () -> new PremiumMember("P1", "Carol", "carol@example.com", null));
    }

    // ---- polymorphism over a list of members ----

    @Test
    void listOfMixedMembersIsHandledPolymorphically() {
        List<Member> members = List.of(
                new RegularMember("R1", "Rita", "rita@example.com"),
                new StudentMember("S1", "Sam", "sam@univ.fr", "Université de Nantes"),
                new PremiumMember("P1", "Paul", "paul@example.com", SUBSCRIPTION_END),
                new RegularMember("R2", "Rémi", "remi@example.com"));

        // No instanceof, no switch on the type: each object answers for itself.
        List<Integer> limits = members.stream().map(Member::maxLoans).toList();
        int totalCapacity = members.stream().mapToInt(Member::maxLoans).sum();
        Map<MembershipType, Long> countByType = members.stream()
                .collect(Collectors.groupingBy(Member::getType, Collectors.counting()));
        Member mostGenerous = members.stream()
                .max((a, b) -> Integer.compare(a.maxLoans(), b.maxLoans()))
                .orElseThrow();

        assertEquals(List.of(3, 5, 10, 3), limits);
        assertEquals(21, totalCapacity);
        assertEquals(Map.of(MembershipType.REGULAR, 2L, MembershipType.STUDENT, 1L, MembershipType.PREMIUM, 1L),
                countByType);
        assertEquals("Paul", mostGenerous.getName());
    }

    @Test
    void libraryAppliesEachMembersOwnLimitInTheSameLoop() {
        List<Member> members = List.of(
                new RegularMember("R1", "Rita", "rita@example.com"),
                new StudentMember("S1", "Sam", "sam@univ.fr", "Université de Nantes"),
                new PremiumMember("P1", "Paul", "paul@example.com", SUBSCRIPTION_END));
        Library library = libraryWithBooks(20, members.size());
        members.forEach(library::registerMember);

        // Same code for every member: borrow the next book until the library refuses.
        Map<String, Integer> borrowed = members.stream().collect(Collectors.toMap(
                Member::getName,
                m -> {
                    int count = 0;
                    try {
                        while (true) {
                            library.borrow("isbn-" + count, m.getId());
                            count++;
                        }
                    } catch (IllegalStateException refused) {
                        return count;
                    }
                }));

        assertEquals(Map.of("Rita", 3, "Sam", 5, "Paul", 10), borrowed);
        members.forEach(m -> assertEquals(m.maxLoans(), m.getBorrowedBooks().size()));
    }

    // ---- borrowed books ----

    @Test
    void addAndRemoveBorrowedBook() {
        member.addBorrowedBook(book);
        assertEquals(List.of(book), member.getBorrowedBooks());

        member.removeBorrowedBook(book);
        assertTrue(member.getBorrowedBooks().isEmpty());
    }

    @Test
    void removeBookNotBorrowedThrows() {
        assertThrows(IllegalStateException.class, () -> member.removeBorrowedBook(book));
    }

    @Test
    void borrowedBooksListIsUnmodifiable() {
        assertThrows(UnsupportedOperationException.class, () -> member.getBorrowedBooks().add(book));
    }

    // ---- unpaid fines ----

    @Test
    void memberWithoutLoanHasNoUnpaidFine() {
        assertEquals(Money.ZERO, member.unpaidFines());
    }

    @Test
    void unpaidFinesSumOnlyTheUnpaidFinesOfAllLoans() {
        LocalDate start = LocalDate.of(2026, 1, 5);
        LoanPolicy policy = LoanPolicy.standard();
        FineCalculator calculator = new StandardFineCalculator();
        Book other = TestBooks.book("978-0132350884", "Clean Code", "Robert C. Martin", 2008);
        Book third = TestBooks.book("978-0321336781", "Java Puzzlers", "Joshua Bloch", 2005);
        Loan oneDayLate = new Loan("L1", book.getCopies().get(0), member, start, policy);
        Loan tenDaysLate = new Loan("L2", other.getCopies().get(0), member, start, policy);
        Loan onTime = new Loan("L3", third.getCopies().get(0), member, start, policy);

        oneDayLate.close(start.plusDays(15), calculator);    // 0.20
        tenDaysLate.close(start.plusDays(24), calculator);   // 2.00
        onTime.close(start.plusDays(14), calculator);        // no fine
        assertEquals(new BigDecimal("2.20"), member.unpaidFines());

        oneDayLate.getFine().orElseThrow().pay();
        assertEquals(new BigDecimal("2.00"), member.unpaidFines());

        tenDaysLate.getFine().orElseThrow().pay();
        assertEquals(Money.ZERO, member.unpaidFines());
    }

    @Test
    void removingOneCopyOfABookHeldTwiceKeepsTheOther() {
        member.addBorrowedBook(book);
        member.addBorrowedBook(book);

        member.removeBorrowedBook(book);

        assertEquals(List.of(book), member.getBorrowedBooks());
    }

    @Test
    void toStringContainsClassNameNameAndBorrowedTitles() {
        assertEquals("RegularMember{name='Alice', borrowedBooks=[]}", member.toString());

        member.addBorrowedBook(book);

        assertEquals("RegularMember{name='Alice', borrowedBooks=[Effective Java]}", member.toString());
    }
}
