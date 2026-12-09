package edu.course.library;

@FunctionalInterface
public interface BorrowEventListener {
    void onBorrowSucceeded(BorrowSucceededEvent event);
}
