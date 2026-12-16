package com.example.library;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CategoryTest {

    @ParameterizedTest(name = "[{index}] code={0}, label={1}")
    @CsvSource({
            "INFO, Informatique",
            "ROM, Roman",
            "SF, 'Science-fiction et fantastique'"
    })
    void validCreationSetsFields(String code, String label) {
        Category category = new Category(code, label);

        assertEquals(code, category.getCode());
        assertEquals(label, category.getLabel());
        assertTrue(category.getBooks().isEmpty());
    }

    // An empty unquoted value is null, '' is the empty string, '   ' is blank.
    @ParameterizedTest(name = "[{index}] code=<{0}>, label=<{1}>")
    @CsvSource({
            ", Informatique",
            "'', Informatique",
            "'   ', Informatique",
            "INFO, ",
            "INFO, ''",
            "INFO, '   '"
    })
    void invalidCreationThrows(String code, String label) {
        assertThrows(IllegalArgumentException.class, () -> new Category(code, label));
    }

    @Test
    void booksContainClassifiedBooks() {
        Category category = new Category("INFO", "Informatique");

        Book cleanCode = new Book("978-0132350884", "Clean Code", 2008,
                new Author("A2", "Robert C. Martin", 1952), category);

        assertEquals(List.of(cleanCode), category.getBooks());
    }

    @Test
    void booksListIsUnmodifiable() {
        Category category = new Category("INFO", "Informatique");

        assertThrows(UnsupportedOperationException.class, () -> category.getBooks().add(null));
    }
}
