package com.example.library;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

/** Smoke test: the demo runs to the end and prints the expected story. */
class LibraryAppTest {

    private final PrintStream originalOut = System.out;
    private final ByteArrayOutputStream output = new ByteArrayOutputStream();

    @BeforeEach
    void captureStandardOutput() {
        System.setOut(new PrintStream(output, true, StandardCharsets.UTF_8));
    }

    @AfterEach
    void restoreStandardOutput() {
        System.setOut(originalOut);
    }

    @Test
    void demoReplaysTheFullScenarioStepByStep() {
        assertDoesNotThrow(() -> LibraryApp.main(new String[0]));

        String text = output.toString(StandardCharsets.UTF_8);
        assertAll(
                () -> assertTrue(text.contains("[Étape 0] 2026-01-05 : État initial")),
                () -> assertTrue(text.contains("Exemplaires disponibles : Effective Java 2/2, Clean Code 1/1, Java Puzzlers 1/1")),
                () -> assertTrue(text.contains("[Étape 1] 2026-01-05 : Sam emprunte les deux exemplaires")),
                () -> assertTrue(text.contains("Emprunt L2 : Sam emprunte 978-0134685991-2 (Effective Java), échéance 2026-01-19")),
                () -> assertTrue(text.contains("Paul tente d'emprunter Effective Java : refusé")),
                () -> assertTrue(text.contains("[Étape 2] 2026-01-08 : Paul réserve Effective Java")),
                () -> assertTrue(text.contains("Sam tente de renouveler L1 : refusé")),
                () -> assertTrue(text.contains("[Étape 3] 2026-01-24 : Sam rend l'exemplaire 978-0134685991-1 avec 5 jours de retard")),
                () -> assertTrue(text.contains("[e-mail simulé via smtp.mediatheque.example] À : Paul <paul@example.com>")),
                () -> assertTrue(text.contains("Emprunt L1 : RETURNED le 2026-01-24, amende 1.00 (payée : false)")),
                () -> assertTrue(text.contains("Exemplaire 978-0134685991-1 : RESERVED")),
                () -> assertTrue(text.contains("Réservation R1 satisfaite : true")),
                () -> assertTrue(text.contains("Sam tente d'emprunter Clean Code : refusé")),
                () -> assertTrue(text.contains("Emprunt L3 : Paul emprunte 978-0134685991-1 (Effective Java), échéance 2026-02-07")),
                () -> assertTrue(text.contains("total encaissé par Claire : 1.00")),
                () -> assertTrue(text.contains("Amendes impayées de Sam : 0.00")),
                () -> assertTrue(text.contains("Emprunt L4 : Sam emprunte 978-0132350884-1 (Clean Code)")),
                () -> assertTrue(text.contains("Bilan : 4 emprunts, dont 3 en cours ; L2 de Sam est en retard : true")));
    }
}
