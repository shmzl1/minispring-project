package edu.course.library;

import java.util.ArrayList;
import java.util.List;

public final class AuditListener implements BorrowEventListener {
    private final List<BorrowSucceededEvent> events = new ArrayList<>();

    @Override
    public void onBorrowSucceeded(BorrowSucceededEvent event) {
        events.add(event);
    }

    public List<BorrowSucceededEvent> events() {
        return List.copyOf(events);
    }
}
