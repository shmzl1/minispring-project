package edu.course.library;

import java.util.ArrayList;
import java.util.List;

public final class EmailNoticeSender implements NoticeSender {
    private final List<Email> sentEmails = new ArrayList<>();

    @Override
    public void send(String recipient, String message) {
        sentEmails.add(new Email(recipient, message));
    }

    public List<Email> sentEmails() {
        return List.copyOf(sentEmails);
    }

    public record Email(String recipient, String message) {}
}
