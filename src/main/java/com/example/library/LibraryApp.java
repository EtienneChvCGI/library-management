package com.example.library;

public class LibraryApp {

    public static void main(String[] args) {
        Library library = new Library();
        library.addBook(new Book("978-0134685991", "Effective Java", "Joshua Bloch", 2018));
        library.addBook(new Book("978-0321336781", "Java Puzzlers", "Joshua Bloch", 2005));
        library.addBook(new Book("978-0132350884", "Clean Code", "Robert C. Martin", 2008));
        library.addBook(new Book("978-1617294945", "Spring in Action", "Craig Walls", 2018));

        System.out.println("Livres au total : " + library.getTotalBooks());
        System.out.println("Livres disponibles : " + library.getAvailableBooks().size());

        Member alice = new Member("Alice");
        String isbn = "978-0134685991";
        library.borrowBook(isbn, alice);
        System.out.println();
        System.out.println("Emprunt : " + library.findByIsbn(isbn).orElseThrow());
        System.out.println("Emprunté par : " + library.getBorrower(isbn).orElseThrow());
        System.out.println("Livres disponibles : " + library.getAvailableBooks().size());

        library.returnBook(isbn, alice);
        System.out.println();
        System.out.println("Retour : " + library.findByIsbn(isbn).orElseThrow());
        System.out.println("Membre : " + alice);
        System.out.println("Livres disponibles : " + library.getAvailableBooks().size());

        for (String author : new String[] {"Joshua Bloch", "Robert C. Martin", "Auteur inconnu"}) {
            System.out.println();
            System.out.println("Livres de " + author + " :");
            var books = library.findByAuthor(author);
            if (books.isEmpty()) {
                System.out.println("  (aucun)");
            }
            books.forEach(book -> System.out.println("  " + book));
        }

        System.out.println();
        System.out.println("Limite : " + Library.MAX_BORROWED_BOOKS_PER_MEMBER + " livres par membre");
        library.borrowBook("978-0134685991", alice);
        library.borrowBook("978-0321336781", alice);
        library.borrowBook("978-0132350884", alice);
        System.out.println("Membre : " + alice);

        try {
            library.borrowBook("978-1617294945", alice);
        } catch (IllegalStateException e) {
            System.out.println("4e emprunt refusé : " + e.getMessage());
        }

        library.returnBook("978-0134685991", alice);
        library.borrowBook("978-1617294945", alice);
        System.out.println("Après un retour, nouvel emprunt accepté : " + alice);
    }
}
