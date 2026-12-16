# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project

Maven project `com.example:library-management`, targeting Java 17 (`maven.compiler.release=17`). Tests use JUnit 5 (`junit-jupiter` 5.10.1), run by `maven-surefire-plugin` 3.2.2.

Code lives in package `com.example.library` (standard Maven layout, tests mirror it under `src/test/java`):

- `Book`: immutable ISBN/title/author/year plus a mutable borrowed flag; `borrow()`/`returnBook()` throw `IllegalStateException` on an invalid transition.
- `Member`: name plus the list of `Book`s it currently holds (exposed read-only). The list is changed only by `Library`, through package-private `addBorrowedBook`/`removeBorrowedBook`.
- `Library`: in-memory list of `Book`s, looked up by ISBN, plus a `Map<Book, Member>` of current borrowers (keyed by `Book` identity; `Book` doesn't override `equals`). `borrowBook(isbn, member)`/`returnBook(isbn, member)` throw `IllegalArgumentException` for a null member, an unknown ISBN or a return by a member who isn't the borrower, and `IllegalStateException` for an invalid transition or when the member already holds `MAX_BORROWED_BOOKS_PER_MEMBER` (3) books. Query methods return unmodifiable lists. Duplicate ISBNs are not rejected.

## Commands

```bash
mvn compile                                   # compile
mvn test                                      # run all tests
mvn test -Dtest=ClassNameTest                 # run one test class
mvn test -Dtest=ClassNameTest#methodName      # run one test method
mvn package                                   # build the jar into target/
mvn clean                                     # delete target/
```

No linter or formatter is configured.

On this machine neither `mvn` nor `java` is on the PATH and `JAVA_HOME` is unset. Run Maven from PowerShell like this:

```powershell
$env:JAVA_HOME = 'C:\Program Files\Eclipse Adoptium\jdk-25.0.5.10002-hotspot'
& 'C:\workspace\apache-maven-3.10.3-bin\apache-maven-3.10.3\bin\mvn.cmd' -B clean test
```
