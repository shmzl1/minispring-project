package edu.course.library;

public record BorrowRecord(String borrowerId, BorrowerType borrowerType, String bookId, int loanDays) {}
