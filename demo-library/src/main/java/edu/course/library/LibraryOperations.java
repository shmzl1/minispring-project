package edu.course.library;

public interface LibraryOperations {
    void borrow(String borrowerId, BorrowerType borrowerType, String bookId);
    void returnBook(String bookId);
}
