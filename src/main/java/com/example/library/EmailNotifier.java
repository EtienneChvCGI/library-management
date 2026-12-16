package com.example.library;

import java.io.PrintStream;

/**
 * Simulated e-mail notifier: prints the e-mail instead of sending it.
 * No network connection is ever opened; {@code smtpHost} is only shown in the output.
 */
public class EmailNotifier implements Notifier {

    private final String smtpHost;
    private final PrintStream out;

    /** Prints to standard output. */
    public EmailNotifier(String smtpHost) {
        this(smtpHost, System.out);
    }

    /** Prints to the given stream (useful in tests). */
    public EmailNotifier(String smtpHost, PrintStream out) {
        this.smtpHost = Validation.requireText(smtpHost, "SMTP host");
        this.out = Validation.requireNonNull(out, "Output stream");
    }

    public String getSmtpHost() {
        return smtpHost;
    }

    @Override
    public void send(Member member, String message) {
        Validation.requireNonNull(member, "Member");
        Validation.requireText(message, "Message");
        out.println("[e-mail simulé via " + smtpHost + "] À : " + member.getName()
                + " <" + member.getEmail() + "> | " + message);
    }
}
