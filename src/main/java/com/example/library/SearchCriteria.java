package com.example.library;

import java.util.Locale;

/**
 * Immutable search filter for {@link Library#search(SearchCriteria)}. A null field means
 * "no filter on this field"; all set filters must match.
 *
 * <pre>SearchCriteria.any().withTitle("java").withAuthor("Joshua Bloch").onlyAvailable()</pre>
 */
public record SearchCriteria(String titleContains, String authorName, String categoryCode, boolean availableOnly) {

    /** Matches every book. */
    public static SearchCriteria any() {
        return new SearchCriteria(null, null, null, false);
    }

    /** Title contains the text, ignoring case. */
    public SearchCriteria withTitle(String text) {
        return new SearchCriteria(Validation.requireText(text, "Title filter"), authorName, categoryCode, availableOnly);
    }

    /** One of the authors has this name, ignoring case. */
    public SearchCriteria withAuthor(String name) {
        return new SearchCriteria(titleContains, Validation.requireText(name, "Author filter"), categoryCode, availableOnly);
    }

    /** The category has this code, ignoring case. */
    public SearchCriteria withCategory(String code) {
        return new SearchCriteria(titleContains, authorName, Validation.requireText(code, "Category filter"), availableOnly);
    }

    /** At least one copy is available. */
    public SearchCriteria onlyAvailable() {
        return new SearchCriteria(titleContains, authorName, categoryCode, true);
    }

    boolean matches(Book book) {
        return (titleContains == null
                        || book.getTitle().toLowerCase(Locale.ROOT).contains(titleContains.toLowerCase(Locale.ROOT)))
                && (authorName == null
                        || book.getAuthors().stream().anyMatch(author -> author.getName().equalsIgnoreCase(authorName)))
                && (categoryCode == null || book.getCategory().getCode().equalsIgnoreCase(categoryCode))
                && (!availableOnly || book.availableCopies() > 0);
    }
}
