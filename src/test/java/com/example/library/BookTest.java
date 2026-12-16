package com.example.library;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.params.provider.EnumSource.Mode.EXCLUDE;

class BookTest {

    private Author bloch;
    private Category category;
    private Book book;

    @BeforeEach
    void setUp() {
        bloch = new Author("A1", "Joshua Bloch", 1961);
        category = new Category("INFO", "Informatique");
        book = new Book("978-0134685991", "Effective Java", 2018, bloch, category);
    }

    // ---- creation ----

    @ParameterizedTest(name = "[{index}] {0} / {1} / {2}")
    @CsvSource({
            "978-0134685991, Effective Java,             2018",
            "978-0132350884, Clean Code,                 2008",
            "978-2070360024, 'L''Étranger, roman',       1942"
    })
    void validCreationSetsFieldsAndLinksAuthorAndCategory(String isbn, String title, int year) {
        Author author = new Author("A9", "Some Author", 1950);
        Category cat = new Category("C9", "Some Category");

        Book created = new Book(isbn, title, year, author, cat);

        assertEquals(isbn, created.getIsbn());
        assertEquals(title, created.getTitle());
        assertEquals(year, created.getPublicationYear());
        assertEquals(List.of(author), created.getAuthors());
        assertSame(cat, created.getCategory());
        assertTrue(created.getCopies().isEmpty());
        assertEquals(List.of(created), author.getBooks());
        assertEquals(List.of(created), cat.getBooks());
    }

    // An empty unquoted value is null, '' is the empty string, '   ' is blank.
    @ParameterizedTest(name = "[{index}] isbn=<{0}>, title=<{1}>, author={2}, category={3}")
    @CsvSource({
            ",      Title, true,  true",
            "'',    Title, true,  true",
            "'   ', Title, true,  true",
            "isbn,  ,      true,  true",
            "isbn,  '',    true,  true",
            "isbn,  '   ', true,  true",
            "isbn,  Title, false, true",
            "isbn,  Title, true,  false"
    })
    void invalidCreationThrowsAndLinksNothing(String isbn, String title, boolean withAuthor, boolean withCategory) {
        Author author = new Author("A9", "Some Author", 1950);
        Category cat = new Category("C9", "Some Category");

        assertThrows(IllegalArgumentException.class, () -> new Book(isbn, title, 2018,
                withAuthor ? author : null, withCategory ? cat : null));
        assertTrue(author.getBooks().isEmpty());
        assertTrue(cat.getBooks().isEmpty());
    }

    // ---- authors ----

    @Test
    void addAuthorLinksBothSides() {
        Author gafter = new Author("A2", "Neal Gafter", 1965);

        book.addAuthor(gafter);

        assertEquals(List.of(bloch, gafter), book.getAuthors());
        assertEquals(List.of(book), gafter.getBooks());
    }

    @Test
    void addNullAuthorThrows() {
        assertThrows(IllegalArgumentException.class, () -> book.addAuthor(null));
        assertEquals(List.of(bloch), book.getAuthors());
    }

    @Test
    void addDuplicateAuthorThrows() {
        assertThrows(IllegalArgumentException.class, () -> book.addAuthor(bloch));
        assertEquals(List.of(bloch), book.getAuthors());
        assertEquals(List.of(book), bloch.getBooks());
    }

    // ---- copies ----

    @ParameterizedTest(name = "[{index}] copyId={0}")
    @CsvSource({"C1", "978-0134685991-1", "a"})
    void addCopyCreatesAvailableCopyOfThisBook(String copyId) {
        BookCopy copy = book.addCopy(copyId);

        assertEquals(copyId, copy.getCopyId());
        assertSame(book, copy.getBook());
        assertEquals(CopyStatus.AVAILABLE, copy.getStatus());
        assertEquals(List.of(copy), book.getCopies());
    }

    @ParameterizedTest(name = "[{index}] copyId=<{0}>")
    @CsvSource(value = {"NULL", "''", "'   '"}, nullValues = "NULL")
    void addCopyWithInvalidIdThrows(String copyId) {
        assertThrows(IllegalArgumentException.class, () -> book.addCopy(copyId));
        assertTrue(book.getCopies().isEmpty());
    }

    @Test
    void addCopyWithDuplicateIdThrows() {
        book.addCopy("C1");

        assertThrows(IllegalArgumentException.class, () -> book.addCopy("C1"));
        assertEquals(1, book.getCopies().size());
    }

    // ---- availableCopies ----

    @ParameterizedTest(name = "[{index}] {0} copies, {1} borrowed, {2} lost -> {3} available")
    @CsvSource({
            "0, 0, 0, 0",
            "1, 0, 0, 1",
            "1, 1, 0, 0",
            "1, 0, 1, 0",
            "3, 0, 0, 3",
            "3, 1, 0, 2",
            "3, 1, 1, 1",
            "3, 2, 1, 0",
            "5, 2, 2, 1"
    })
    void availableCopiesCountsOnlyAvailableCopies(int copies, int borrowed, int lost, int expected) {
        for (int i = 1; i <= copies; i++) {
            book.addCopy("C" + i);
        }
        List<BookCopy> all = book.getCopies();
        all.subList(0, borrowed).forEach(BookCopy::markBorrowed);
        all.subList(borrowed, borrowed + lost).forEach(BookCopy::markLost);

        assertEquals(expected, book.availableCopies());
        assertEquals(copies, book.getCopies().size());
    }

    @ParameterizedTest(name = "[{index}] single copy {0} is not counted")
    @EnumSource(value = CopyStatus.class, mode = EXCLUDE, names = "AVAILABLE")
    void copyThatIsNotAvailableIsNotCounted(CopyStatus status) {
        BookCopyTest.bringTo(book.addCopy("C1"), status);

        assertEquals(0, book.availableCopies());
    }

    @Test
    void availableCopiesGoesBackUpAfterReturn() {
        BookCopy copy = book.addCopy("C1");
        book.addCopy("C2");
        copy.markBorrowed();
        assertEquals(1, book.availableCopies());

        copy.markReturned();

        assertEquals(2, book.availableCopies());
    }

    // ---- misc ----

    @Test
    void removeCopyOfAnotherBookThrows() {
        BookCopy own = book.addCopy("C1");
        BookCopy foreign = TestBooks.book("978-0132350884", "Clean Code", "Robert C. Martin", 2008)
                .getCopies().get(0);

        assertThrows(IllegalArgumentException.class, () -> book.removeCopy(foreign));
        assertEquals(List.of(own), book.getCopies());

        book.removeCopy(own);

        assertTrue(book.getCopies().isEmpty());
    }

    @Test
    void returnedListsAreUnmodifiable() {
        assertThrows(UnsupportedOperationException.class, () -> book.getAuthors().add(bloch));
        assertThrows(UnsupportedOperationException.class, () -> book.getCopies().clear());
    }

    @Test
    void toStringContainsMainFields() {
        book.addCopy("C1");

        String text = book.toString();

        assertTrue(text.contains("978-0134685991"));
        assertTrue(text.contains("Effective Java"));
        assertTrue(text.contains("Joshua Bloch"));
        assertTrue(text.contains("2018"));
        assertTrue(text.contains("Informatique"));
        assertTrue(text.contains("availableCopies=1/1"));
    }
}
