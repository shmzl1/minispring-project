package edu.course.library;

public interface BorrowEventPublisher {
    void publish(BorrowSucceededEvent event);
}
