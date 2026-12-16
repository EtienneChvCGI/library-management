package com.example.library;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AuthorTest {

    @ParameterizedTest(name = "[{index}] id={0}, name={1}, birthYear={2}")
    @CsvSource({
            "A1, Joshua Bloch, 1961",
            "A2, Robert C. Martin, 1952",
            "X, Q, 0"
    })
    void validCreationSetsFields(String id, String name, int birthYear) {
        Author author = new Author(id, name, birthYear);

        assertEquals(id, author.getId());
        assertEquals(name, author.getName());
        assertEquals(birthYear, author.getBirthYear());
        assertTrue(author.getBooks().isEmpty());
    }

    // An empty unquoted value is null, '' is the empty string, '   ' is blank.
    @ParameterizedTest(name = "[{index}] id=<{0}>, name=<{1}>")
    @CsvSource({
            ", Joshua Bloch",
            "'', Joshua Bloch",
            "'   ', Joshua Bloch",
            "A1, ",
            "A1, ''",
            "A1, '   '"
    })
    void invalidCreationThrows(String id, String name) {
        assertThrows(IllegalArgumentException.class, () -> new Author(id, name, 1961));
    }

    @Test
    void booksContainWrittenBooksInOrder() {
        Author author = new Author("A1", "Joshua Bloch", 1961);
        Category category = new Category("INFO", "Informatique");

        Book effectiveJava = new Book("978-0134685991", "Effective Java", 2018, author, category);
        Book puzzlers = new Book("978-0321336781", "Java Puzzlers", 2005, author, category);

        assertEquals(List.of(effectiveJava, puzzlers), author.getBooks());
    }

    @Test
    void booksListIsUnmodifiable() {
        Author author = new Author("A1", "Joshua Bloch", 1961);

        assertThrows(UnsupportedOperationException.class, () -> author.getBooks().add(null));
    }
}
