package com.example.library;

import java.util.ArrayList;
import java.util.List;

/** Test double: keeps every notification instead of sending it. */
final class RecordingNotifier implements Notifier {

    record Sent(Member member, String message) {
    }

    final List<Sent> sent = new ArrayList<>();

    @Override
    public void send(Member member, String message) {
        sent.add(new Sent(member, message));
    }
}
