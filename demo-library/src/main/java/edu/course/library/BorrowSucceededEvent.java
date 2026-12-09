package edu.course.library;

public record BorrowSucceededEvent(String borrowerId, BorrowerType borrowerType, String bookId, int loanDays) {}
