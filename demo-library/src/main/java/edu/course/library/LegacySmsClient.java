package edu.course.library;

import java.util.ArrayList;
import java.util.List;

public final class LegacySmsClient {
    private final boolean accepted;
    private final List<TextMessage> attempts = new ArrayList<>();

    public LegacySmsClient() {
        this(true);
    }

    LegacySmsClient(boolean accepted) {
        this.accepted = accepted;
    }

    public boolean pushText(String phone, String text) {
        attempts.add(new TextMessage(phone, text));
        return accepted;
    }

    List<TextMessage> attempts() {
        return List.copyOf(attempts);
    }

    record TextMessage(String phone, String text) {}
}
