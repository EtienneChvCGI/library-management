package com.example.library;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.stream.Collectors;

/**
 * Console demo that replays the full scenario: a Student borrows both copies of a book,
 * a Premium member reserves it, the Student returns one copy 5 days late (fine 1.00),
 * the Premium member is notified and borrows the copy set aside, then the librarian collects the fine.
 */
public class LibraryApp {

    private static final String EFFECTIVE_JAVA = "978-0134685991";
    private static final String CLEAN_CODE = "978-0132350884";

    public static void main(String[] args) {
        DemoClock clock = new DemoClock(LocalDate.of(2026, 1, 5));
        Library library = new Library("Médiathèque centrale", LoanPolicy.standard(), new StandardFineCalculator(),
                new EmailNotifier("smtp.mediatheque.example"), clock);
        Librarian claire = new Librarian("B1", "Claire", library);

        Category informatique = new Category("INFO", "Informatique");
        Author bloch = new Author("A1", "Joshua Bloch", 1961);
        Author martin = new Author("A2", "Robert C. Martin", 1952);
        Book effectiveJava = new Book(EFFECTIVE_JAVA, "Effective Java", 2018, bloch, informatique);
        Book cleanCode = new Book(CLEAN_CODE, "Clean Code", 2008, martin, informatique);
        Book puzzlers = new Book("978-0321336781", "Java Puzzlers", 2005, bloch, informatique);
        for (Book book : new Book[] {effectiveJava, cleanCode, puzzlers}) {
            library.addBook(book);
            claire.addCopy(book);
        }
        claire.addCopy(effectiveJava);

        Member sam = new StudentMember("S1", "Sam", "sam@univ.fr", "Université de Nantes");
        Member paul = new PremiumMember("P1", "Paul", "paul@example.com", LocalDate.of(2027, 12, 31));
        library.registerMember(sam);
        library.registerMember(paul);

        System.out.println("=== " + library.getName() + " : scénario emprunt, réservation et retour en retard ===");

        step(0, library, "État initial");
        System.out.println("  Membres : " + describe(sam) + ", " + describe(paul));
        printAvailability(library);

        step(1, library, "Sam emprunte les deux exemplaires d'Effective Java");
        Loan samLoan1 = library.borrow(EFFECTIVE_JAVA, "S1");
        Loan samLoan2 = library.borrow(EFFECTIVE_JAVA, "S1");
        printLoan(samLoan1);
        printLoan(samLoan2);
        printAvailability(library);
        attempt("Paul tente d'emprunter Effective Java", () -> library.borrow(EFFECTIVE_JAVA, "P1"));

        clock.advanceDays(3);
        step(2, library, "Paul réserve Effective Java");
        Reservation reservation = library.reserve(EFFECTIVE_JAVA, "P1");
        System.out.println("  Réservation " + reservation.getId() + " de " + reservation.getMember().getName()
                + " : active = " + reservation.isActive());
        attempt("Sam tente de renouveler " + samLoan1.getId(), () -> library.renew(samLoan1.getCopy().getCopyId()));

        clock.setToday(samLoan1.getDueDate().plusDays(5));
        step(3, library, "Sam rend l'exemplaire " + samLoan1.getCopy().getCopyId() + " avec 5 jours de retard");
        library.giveBack(samLoan1.getCopy().getCopyId());
        Fine fine = samLoan1.getFine().orElseThrow();
        System.out.println("  Emprunt " + samLoan1.getId() + " : " + samLoan1.getStatus() + " le "
                + samLoan1.getReturnedAt() + ", amende " + fine.getAmount() + " (payée : " + fine.isPaid() + ")");
        System.out.println("  Exemplaire " + samLoan1.getCopy().getCopyId() + " : " + samLoan1.getCopy().getStatus()
                + " (mis de côté pour Paul)");
        System.out.println("  Réservation " + reservation.getId() + " satisfaite : " + reservation.isFulfilled());
        System.out.println("  Amendes impayées de Sam : " + sam.unpaidFines());
        printAvailability(library);
        attempt("Sam tente d'emprunter Clean Code", () -> library.borrow(CLEAN_CODE, "S1"));

        step(4, library, "Paul emprunte l'exemplaire mis de côté");
        Loan paulLoan = library.borrow(EFFECTIVE_JAVA, "P1");
        printLoan(paulLoan);
        printAvailability(library);

        step(5, library, "Claire encaisse l'amende de Sam");
        claire.collectFine(fine);
        System.out.println("  Amende " + fine.getId() + " payée : " + fine.isPaid()
                + ", total encaissé par Claire : " + claire.getCollectedFines());
        System.out.println("  Amendes impayées de Sam : " + sam.unpaidFines());
        printLoan(library.borrow(CLEAN_CODE, "S1"));

        System.out.println();
        System.out.println("Bilan : " + library.getLoans().size() + " emprunts, dont "
                + library.getActiveLoans().size() + " en cours ; " + samLoan2.getId()
                + " de Sam est en retard : " + samLoan2.isOverdue(library.today()));
    }

    private static void step(int number, Library library, String title) {
        System.out.println();
        System.out.println("[Étape " + number + "] " + library.today() + " : " + title);
    }

    private static String describe(Member member) {
        return member.getName() + " (" + member.getType() + ", " + member.maxLoans() + " emprunts max)";
    }

    private static void printLoan(Loan loan) {
        System.out.println("  Emprunt " + loan.getId() + " : " + loan.getMember().getName() + " emprunte "
                + loan.getCopy().getCopyId() + " (" + loan.getCopy().getBook().getTitle()
                + "), échéance " + loan.getDueDate());
    }

    private static void printAvailability(Library library) {
        System.out.println("  Exemplaires disponibles : " + library.getBooks().stream()
                .map(book -> book.getTitle() + " " + book.availableCopies() + "/" + book.getCopies().size())
                .collect(Collectors.joining(", ")));
    }

    private static void attempt(String action, Runnable operation) {
        try {
            operation.run();
            System.out.println("  " + action + " : accepté");
        } catch (IllegalStateException e) {
            System.out.println("  " + action + " : refusé (" + e.getMessage() + ")");
        }
    }

    /** Clock whose date the demo moves forward, so that the library sees time pass. */
    private static final class DemoClock extends Clock {

        private LocalDate today;

        DemoClock(LocalDate today) {
            this.today = today;
        }

        void setToday(LocalDate date) {
            today = date;
        }

        void advanceDays(long days) {
            today = today.plusDays(days);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return Clock.fixed(instant(), zone);
        }

        @Override
        public Instant instant() {
            return today.atStartOfDay(ZoneOffset.UTC).toInstant();
        }
    }
}
