package edu.course.library;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

public final class DefaultBorrowEventPublisher implements BorrowEventPublisher {
    private final Set<BorrowEventListener> listeners = new LinkedHashSet<>();

    public void addListener(BorrowEventListener listener) {
        listeners.add(Objects.requireNonNull(listener, "Borrow event listener"));
    }

    @Override
    public void publish(BorrowSucceededEvent event) {
        Objects.requireNonNull(event, "Borrow succeeded event");
        RuntimeException firstFailure = null;
        for (BorrowEventListener listener : List.copyOf(listeners)) {
            try {
                listener.onBorrowSucceeded(event);
            } catch (RuntimeException failure) {
                if (firstFailure == null) {
                    firstFailure = failure;
                } else if (firstFailure != failure) {
                    firstFailure.addSuppressed(failure);
                }
            }
        }
        if (firstFailure != null) {
            throw firstFailure;
        }
    }
}
