package edu.course.library;

public record ReturnCommand(LibraryOperations library, String bookId) implements LibraryCommand {
    @Override
    public void execute() {
        library.returnBook(bookId);
    }
}
