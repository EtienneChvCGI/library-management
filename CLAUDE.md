# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project

Maven project `com.example:library-management`, targeting Java 17 (`maven.compiler.release=17`). Tests use JUnit 5 (`junit-jupiter` 5.10.1) and Mockito 5.20.0, run by `maven-surefire-plugin` 3.2.2. JaCoCo 0.8.14 (`jacoco-maven-plugin`) measures coverage; 0.8.14 or later is required to instrument classes on the Java 25 JDK used here.

Code lives in package `com.example.library` (standard Maven layout, tests mirror it under `src/test/java`):

The code is being built step by step toward the class diagram in `src/docs/` (17 classes and interfaces, 3 enums); the code adds `RegularMember`, `SearchCriteria` and `ProgressiveFineCalculator` (20 classes and interfaces). `src/docs/DIAGRAMME.md` describes the model as implemented (Mermaid diagram, relations, justified gaps from the PNG): update it when a class, method or relation changes. Exception rule: `IllegalArgumentException` for invalid or unknown data, `IllegalStateException` for an operation forbidden in the current state. No class overrides `equals`, so objects are compared by identity. Text arguments are validated with the package-private `Validation` helper.

- Enums: `MembershipType`, `LoanStatus` and `CopyStatus`. `LoanStatus.OVERDUE` and `LOST` are not used yet.
- Money is always `BigDecimal`, never `double`. The package-private `Money` helper rounds amounts to 2 decimals with `HALF_EVEN`. Values that get multiplied, like a rate, keep their full precision; only the result is rounded. Validated values (rates, caps, fine amounts) must be at most `Money.MAX_VALUE` (1 000 000.00) and have at most `Money.MAX_DECIMALS` (10) significant decimals, checked before any rounding; exception messages shorten the rejected value. `MoneyTest` covers these bounds.
- `FineCalculator.compute(daysLate): BigDecimal`. `StandardFineCalculator` charges 0.20 per day late, capped at 10.00 (the no-arg constructor uses these values).
  - `ProgressiveFineCalculator(initialRate, initialDays, laterRate, cap)` charges by tiers: 0.20 per day for the first 7 days late, then 0.50 per day, capped at 10.00 (reached at 25 days; the no-arg constructor uses these values). A decreasing scale is accepted. It is used only when injected into `Library`; the demo and the existing tests use `StandardFineCalculator`.
- `Fine` (id, amount, paid): `pay()` throws `IllegalStateException` if the fine is already paid.
- `LoanPolicy` (maxLoans, loanDays, maxRenewals):
  - `standard()` is 10 / 14 / 2;
  - `dueDate(from)` is `from + loanDays`;
  - `canBorrow(member)` is false if the member has unpaid fines or already holds `min(maxLoans, member.maxLoans())` books.
- `Loan` (copy, member, borrowedAt, dueDate, returnedAt, status, renewals, optional `Fine`):
  - The constructor marks the copy borrowed and throws `IllegalStateException` if it isn't available. It also records the loan and the book on the member; `close` removes the book again.
  - `renew(today)` adds `loanDays` to the due date. It is refused when the loan is closed, overdue on `today`, or already renewed `maxRenewals` times.
  - `isOverdue(date)` is true only for an active loan when `date` is after the due date.
  - `close(returnDate, calculator)` returns the copy, sets the status to `RETURNED`, and creates a `Fine` only if the computed amount is above zero.
  - `sendReminder(today, notifier)` sends a due-date reminder, or an overdue notice, to the borrower. It is `@Deprecated`: its tests in `LoanTest` use `@SuppressWarnings("deprecation")`. `sendReminder(today, notifier, calculator)` does the same, but its overdue notice also states the fine due to date (`calculator.compute(daysLate)`); it never creates a `Fine` and doesn't change the loan.
- `Notifier.send(member, message)` is always injected where it is used: through the `Reservation` constructor, and as a parameter of `Loan.sendReminder`.
  - `EmailNotifier(smtpHost[, PrintStream])` only prints a simulated e-mail (to `System.out` by default) and never sends anything.
- `Reservation` (id, member, book, createdAt, notifier) is active until it is cancelled or fulfilled.
  - `cancel()` deactivates it.
  - `fulfill(copy)` requires an `AVAILABLE` copy of the same book. It marks the copy `RESERVED`, ends the reservation and notifies the member.
  - Both throw `IllegalStateException` once the reservation is no longer active.
- `Author` (id, name, birthYear) and `Category` (code, label): each exposes its `Book`s read-only. The `Book` constructor and `Book.addAuthor` fill these lists through package-private `addBook`.
- `Book`: ISBN, title, year, one `Category`, at least one `Author` (passed to the constructor; more via `addAuthor`) and its `BookCopy` copies.
  - The book creates and owns its copies through `addCopy(copyId)`; a copyId must be unique within the book.
  - `availableCopies()` counts the copies whose status is `AVAILABLE`.
- `BookCopy`: copyId, owning book and a `CopyStatus`.
  - `markBorrowed()` and `markReserved()` work only from `AVAILABLE`.
  - `markReturned()` works only from `BORROWED`, and `releaseReservation()` only from `RESERVED` (both lead back to `AVAILABLE`).
  - `markLost()` works from any status except `LOST`.
  - A reserved copy must be released before it can be borrowed.
- `Member` (abstract): id, name, email and `MembershipType`, plus its loans and the list of `Book`s it currently holds (both exposed read-only).
  - Id and name must not be blank. The email must not be blank and must contain `@`.
  - Subclasses: `RegularMember`, `StudentMember` (school) and `PremiumMember` (subscriptionEnd). Each passes its own `MembershipType` to the constructor, so the type always matches the class.
  - `maxLoans()` is abstract: Regular 3, Student 5, Premium 10 (each subclass has a `MAX_LOANS` constant).
  - `unpaidFines()` sums the unpaid fines of its loans as a `BigDecimal`.
  - Both lists are changed only by `Loan`, through package-private `addLoan`, `addBorrowedBook` and `removeBorrowedBook`.
- `Library(name, LoanPolicy, FineCalculator, Notifier, Clock)`: the facade. "Today" is always `LocalDate.now(clock)`. Catalogue entries are keyed by ISBN and members by id, and both reject duplicates.
  - `borrow(isbn, memberId)` returns a `Loan` due `loanDays` after today. It throws `IllegalArgumentException` for an unknown ISBN or member, and `IllegalStateException` in these cases:
    - the member has unpaid fines;
    - the member has reached `min(policy.maxLoans, member.maxLoans())`;
    - no copy is available to them.
  - A member may hold several copies of the same book.
  - A copy set aside for the member by a fulfilled reservation is used first, and nobody else can borrow it.
  - `giveBack(copyId)` closes the active loan today (a late return creates a fine) and returns the loan. The copy then goes to the oldest active reservation of the book, which notifies its member. It throws `IllegalArgumentException` for an unknown copy and `IllegalStateException` if the copy is not on loan.
  - `renew(copyId)` renews the active loan of a copy as of today. It is refused with `IllegalStateException` when the book has an active reservation; otherwise the rules of `Loan.renew` apply. Prefer it over calling `Loan.renew` directly.
  - `reserve(isbn, memberId)` is allowed only when no copy is available, and only if the member doesn't already hold the book, wait for it, or have a copy set aside.
  - `search(SearchCriteria)`: `SearchCriteria.any().withTitle(..).withAuthor(..).withCategory(..).onlyAvailable()`. All filters ignore case, and a filter that is not set matches everything.
  - `sendReminders()` notifies every active loan that is overdue or due within `REMINDER_DAYS_BEFORE_DUE` (3) days, and returns how many reminders it sent. The overdue notice states the fine computed by the injected `FineCalculator`. Loans whose copy is `LOST` are skipped. No state is changed (no `Fine`, status or due date).
  - Copy ids must be unique across the library: `requireCopy` throws `IllegalArgumentException` if an id is unknown or ambiguous.
  - Query methods return unmodifiable lists.
- `Librarian(id, name, library)` adds itself to the library's staff.
  - `addCopy(book)` generates the id `<isbn>-<n>`, skipping any `n` already used by a copy anywhere in the library. The book must be in the catalogue, and the new copy goes straight to a waiting reservation if there is one.
  - `removeCopy(copyId)` only removes an `AVAILABLE` or `LOST` copy.
  - `collectFine(fine)` pays a fine of this library and adds it to `getCollectedFines()`.

Test fixtures:
- `TestBooks.book(isbn, title, authorName, year)` builds a book with one author, a shared category and a single copy.
- `TestMembers.create(type)` builds the `Member` subclass that matches a `MembershipType`.
- `RecordingNotifier` is a fake `Notifier` that keeps the sent messages in its `sent` list.
- `LibraryScenarioTest` is the end-to-end scenario: borrow both copies, reserve, late return, notification, borrow by the waiting member. It checks the state after each step with `assertAll`.
- `LibraryApp.main` replays the `LibraryScenarioTest` scenario in the console, step by step, then the librarian collects the fine. Its private `DemoClock` moves the date forward.
- `LibraryAppTest` runs `LibraryApp.main` with `System.out` captured and checks key lines of the demo output. Update it when you change the demo's messages.
- `MutableClock(today)` is a `Clock` that delegates to a `Clock.fixed(...)`, which `setToday(date)` and `advanceDays(n)` replace so that time can pass within a test.
- Mockito (`mockito-junit-jupiter`, test scope) is used with `@ExtendWith(MockitoExtension.class)`, for example in `ReservationNotifierMockTest`, and in `LibraryTest`, which mocks the `Notifier` and groups its tests in `@Nested` classes.
  - Surefire loads Mockito as a `-javaagent`: `maven-dependency-plugin:properties` provides the jar path.
  - Don't remove that `argLine`, or Mockito falls back to self-attaching, which future JDKs refuse.
  - Strict stubs are on: an unused `when(...)` makes the test fail.
- `BookCopyTest.bringTo(copy, status)` puts a fresh copy into any `CopyStatus` using the public transitions.

## Commands

```bash
mvn compile                                   # compile
mvn test                                      # run all tests
mvn test -Dtest=ClassNameTest                 # run one test class
mvn test -Dtest=ClassNameTest#methodName      # run one test method
mvn package                                   # build the jar into target/
mvn clean                                     # delete target/
```

Every `mvn test` also writes a coverage report to `target/site/jacoco/` (`index.html`, `jacoco.xml` and `jacoco.csv`), since `jacoco:report` is bound to the `test` phase. The Surefire `argLine` starts with `@{argLine}` so that the JaCoCo agent set by `jacoco:prepare-agent` is kept next to the Mockito agent. Without it, coverage silently drops to 0 %.

No linter or formatter is configured.

On this machine neither `mvn` nor `java` is on the PATH and `JAVA_HOME` is unset. Run Maven from PowerShell like this:

```powershell
$env:JAVA_HOME = 'C:\Program Files\Eclipse Adoptium\jdk-25.0.5.10002-hotspot'
& 'C:\workspace\apache-maven-3.10.3-bin\apache-maven-3.10.3\bin\mvn.cmd' -B clean test
```

## Carte du projet

Vue d'ensemble rapide. Le détail de chaque méthode est dans la section « Project » ci-dessus et dans `src/docs/DIAGRAMME.md`.

### Règles à respecter

- **Horloge injectée.** La date du jour vient toujours d'une `java.time.Clock` injectée (constructeur de `Library`), lue par `LocalDate.now(clock)` dans `Library.today()`. N'appelez jamais `LocalDate.now()` sans horloge. Les méthodes du domaine (`Loan.renew`, `close`, `isOverdue`, `sendReminder`) reçoivent la date en paramètre.
- **Montants en `BigDecimal`**, jamais `double`. Arrondi à 2 décimales en `HALF_EVEN` via `Money`. Seul le résultat est arrondi, pas le taux.
- **Exceptions.** `IllegalArgumentException` pour une donnée invalide ou inconnue, `IllegalStateException` pour une opération interdite dans l'état courant.

### Packages et classes

Un seul package, `com.example.library` (`src/main/java`), dont les tests reprennent la structure sous `src/test/java`.

| Domaine | Classe | Rôle |
|---|---|---|
| Façade | `Library` | Catalogue, membres, prêts, réservations, recherche, rappels. Reçoit `LoanPolicy`, `FineCalculator`, `Notifier` et `Clock` par injection. |
| Façade | `Librarian` | Personnel : ajoute et retire des exemplaires, encaisse les amendes. |
| Façade | `LibraryApp` | Démo console (`main`) du scénario complet, avec une horloge interne `DemoClock`. |
| Catalogue | `Book` | Livre (ISBN, titre, année, catégorie, auteurs). Crée et possède ses exemplaires. |
| Catalogue | `BookCopy` | Exemplaire physique et sa machine à états `CopyStatus`. |
| Catalogue | `Author`, `Category` | Auteur et catégorie. Chacun expose ses livres en lecture seule. |
| Catalogue | `SearchCriteria` | Critères de recherche combinables (titre, auteur, catégorie, disponibles seulement), sans tenir compte de la casse. |
| Membres | `Member` (abstraite) | Identité, e-mail, prêts et livres détenus, total des amendes impayées. |
| Membres | `RegularMember`, `StudentMember`, `PremiumMember` | Types de membres, chacun avec sa limite `MAX_LOANS`. |
| Prêts | `Loan` | Un emprunt : échéance, renouvellements, clôture, amende éventuelle, rappel. |
| Prêts | `LoanPolicy` | Politique de prêt (nombre maximal de prêts, durée, renouvellements). |
| Amendes | `Fine` | Amende (montant, payée ou non). |
| Amendes | `FineCalculator` / `StandardFineCalculator`, `ProgressiveFineCalculator` | Calcul de l'amende selon le nombre de jours de retard : taux unique, ou barème par tranches. |
| Réservations | `Reservation` | File d'attente d'un membre pour un livre. Notifie le membre quand un exemplaire lui est réservé. |
| Notification | `Notifier` / `EmailNotifier` | Envoi des messages. `EmailNotifier` simule un e-mail sur la console et n'envoie rien. |
| Énumérations | `MembershipType`, `LoanStatus`, `CopyStatus` | Types de membre, statuts de prêt et d'exemplaire. |
| Utilitaires | `Validation`, `Money` (package-private) | Contrôle des arguments texte et non nuls, arrondi des montants. |

### Règles métier

- **Politique de prêt** (`LoanPolicy.standard()`) : 14 jours de prêt, 2 renouvellements au plus, plafond global de 10 prêts. Un renouvellement ajoute 14 jours à l'échéance. Il est refusé si le prêt est clos ou en retard, si le nombre de renouvellements est atteint, ou (via `Library.renew`) si le livre a une réservation active.
- **Limites par type de membre** : Regular 3, Student 5, Premium 10. La limite effective est `min(policy.maxLoans, member.maxLoans())`. Un membre qui a une amende impayée ne peut pas emprunter.
- **Amendes** (`StandardFineCalculator`) : 0,20 par jour de retard, plafonnées à 10,00. Barème optionnel `ProgressiveFineCalculator`, injecté par le constructeur de `Library` : 0,20 par jour les 7 premiers jours, puis 0,50, plafond de 10,00 atteint à 25 jours. Une amende n'est créée au retour que si le montant dépasse zéro. Elle ne se paie qu'une fois (`Fine.pay()`). `Librarian.collectFine` la paie et l'ajoute aux amendes encaissées. Un rappel n'en crée jamais.
- **Réservations** : on ne peut réserver un livre que si aucun exemplaire n'est disponible, et le membre ne doit ni le détenir, ni l'attendre déjà, ni en avoir un exemplaire mis de côté. Au retour, l'exemplaire va à la plus ancienne réservation active (statut `RESERVED`), et son membre est notifié. Lui seul peut ensuite l'emprunter.
- **Rappels** : `Library.sendReminders()` notifie les prêts en retard ou dont l'échéance tombe dans les 3 jours. L'avis de retard indique le montant de l'amende due à ce jour (calculé par le `FineCalculator` injecté). Les prêts dont l'exemplaire est perdu (`CopyStatus.LOST`) sont ignorés.

### Commandes

```bash
mvn -q compile      # compilation silencieuse
mvn clean test      # tous les tests, avec rapport JaCoCo dans target/site/jacoco/
```

Sur cette machine, lancez-les avec le `mvn.cmd` et le `JAVA_HOME` indiqués plus haut.

### Outils de test

- **JUnit 5** : `@Nested`, tests paramétrés (par exemple avec l'énumération `LateReturn`, qui donne les scénarios de retard et l'amende attendue, ou avec le `@CsvSource` des seuils dans `ProgressiveFineCalculatorTest`), `assertAll`. La classe `@Nested` `ProgressiveFines` de `LibraryTest` utilise une `Library` construite avec `ProgressiveFineCalculator`.
- **Mockito** (`@ExtendWith(MockitoExtension.class)`, stubs stricts) pour simuler le `Notifier`, dans `LibraryTest` et `ReservationNotifierMockTest`. La classe `@Nested` `DueReminders` de `LibraryTest` mocke aussi le `FineCalculator`. Mockito est chargé comme `-javaagent` par Surefire.
- **Horloge de test `MutableClock`** : `setToday(date)` et `advanceDays(n)` font passer le temps dans un test. Pour une date figée, utilisez `Clock.fixed(...)`.
- **Faux et fixtures** : `RecordingNotifier` (garde les messages envoyés), `TestBooks`, `TestMembers`, `BookCopyTest.bringTo`.
