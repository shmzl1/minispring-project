package edu.course.library;

public record BorrowCommand(LibraryOperations library, String borrowerId,
                            BorrowerType borrowerType, String bookId) implements LibraryCommand {
    @Override
    public void execute() {
        library.borrow(borrowerId, borrowerType, bookId);
    }
}
