package com.example.library;

/** Sends a message to a member. Injected into the classes that need to notify someone. */
public interface Notifier {

    /**
     * @throws IllegalArgumentException if the member is null or the message is null or blank
     */
    void send(Member member, String message);
}
