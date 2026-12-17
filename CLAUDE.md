# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project

Maven project `com.example:library-management`, targeting Java 17 (`maven.compiler.release=17`). Tests use JUnit 5 (`junit-jupiter` 5.10.1) and Mockito 5.20.0, run by `maven-surefire-plugin` 3.2.2. JaCoCo 0.8.14 (`jacoco-maven-plugin`) measures coverage; 0.8.14 or later is required to instrument classes on the Java 25 JDK used here.

Code lives in package `com.example.library` (standard Maven layout, tests mirror it under `src/test/java`):

The code is being built step by step toward the class diagram in `src/docs/` (17 classes and interfaces, 3 enums). `src/docs/DIAGRAMME.md` describes the model as implemented (Mermaid diagram, relations, justified gaps from the PNG): update it when a class, method or relation changes. Exception rule: `IllegalArgumentException` for invalid or unknown data, `IllegalStateException` for an operation forbidden in the current state. No class overrides `equals`, so objects are compared by identity. Text arguments are validated with the package-private `Validation` helper.

- Enums: `MembershipType`, `LoanStatus` and `CopyStatus`. `LoanStatus.OVERDUE` and `LOST` are not used yet.
- Money is always `BigDecimal`, never `double`. The package-private `Money` helper rounds amounts to 2 decimals with `HALF_EVEN`. Values that get multiplied, like a rate, keep their full precision; only the result is rounded.
- `FineCalculator.compute(daysLate): BigDecimal`. `StandardFineCalculator` charges 0.20 per day late, capped at 10.00 (the no-arg constructor uses these values).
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
  - `sendReminder(today, notifier)` sends a due-date reminder, or an overdue notice, to the borrower.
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
  - `sendReminders()` notifies every active loan that is overdue or due within `REMINDER_DAYS_BEFORE_DUE` (2) days, and returns how many reminders it sent.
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
