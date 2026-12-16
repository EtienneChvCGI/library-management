package com.example.library;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class EmailNotifierTest {

    private ByteArrayOutputStream output;
    private EmailNotifier notifier;

    @BeforeEach
    void setUp() {
        output = new ByteArrayOutputStream();
        notifier = new EmailNotifier("smtp.example.com", new PrintStream(output, true, StandardCharsets.UTF_8));
    }

    private String printed() {
        return output.toString(StandardCharsets.UTF_8);
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @EnumSource(MembershipType.class)
    void sendPrintsSimulatedEmailForAnyMember(MembershipType type) {
        Member member = TestMembers.create(type);

        notifier.send(member, "Votre livre est disponible.");

        String text = printed();
        assertTrue(text.contains("simulé"));
        assertTrue(text.contains("smtp.example.com"));
        assertTrue(text.contains(member.getName()));
        assertTrue(text.contains(member.getEmail()));
        assertTrue(text.contains("Votre livre est disponible."));
        assertEquals(1, text.lines().count());
    }

    @Test
    void eachSendPrintsOneLine() {
        Member member = TestMembers.create(MembershipType.REGULAR);

        notifier.send(member, "Premier");
        notifier.send(member, "Second");

        assertEquals(2, printed().lines().count());
    }

    @Test
    void nullMemberThrowsAndPrintsNothing() {
        assertThrows(IllegalArgumentException.class, () -> notifier.send(null, "Bonjour"));
        assertEquals("", printed());
    }

    @ParameterizedTest(name = "[{index}] message=<{0}>")
    @CsvSource(value = {"NULL", "''", "'   '"}, nullValues = "NULL")
    void blankMessageThrowsAndPrintsNothing(String message) {
        Member member = TestMembers.create(MembershipType.REGULAR);

        assertThrows(IllegalArgumentException.class, () -> notifier.send(member, message));
        assertEquals("", printed());
    }

    @ParameterizedTest(name = "[{index}] smtpHost=<{0}>")
    @CsvSource(value = {"NULL", "''", "'   '"}, nullValues = "NULL")
    void blankSmtpHostThrows(String smtpHost) {
        assertThrows(IllegalArgumentException.class, () -> new EmailNotifier(smtpHost));
    }

    @Test
    void nullOutputStreamThrows() {
        assertThrows(IllegalArgumentException.class, () -> new EmailNotifier("smtp.example.com", null));
    }

    @Test
    void defaultConstructorKeepsSmtpHost() {
        assertEquals("smtp.example.com", new EmailNotifier("smtp.example.com").getSmtpHost());
    }
}
