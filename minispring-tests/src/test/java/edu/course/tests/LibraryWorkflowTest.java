package edu.course.tests;

import edu.course.library.*;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

import static edu.course.library.BookState.*;
import static edu.course.library.BorrowerType.*;
import static org.junit.jupiter.api.Assertions.*;

class LibraryWorkflowTest {
    private final LibraryRepository books = new LibraryRepository();
    private final List<BorrowSucceededEvent> events = new ArrayList<>();
    private final LibraryOperations library = new LibraryService(books, new StudentBorrowRule(),
            new TeacherBorrowRule(), event -> {
                // 监听者收到事件时，应当已经能读取刚写入的记录。
                BorrowRecord latest = books.records().getLast();
                assertEquals(new BorrowSucceededEvent(latest.borrowerId(), latest.borrowerType(),
                        latest.bookId(), latest.loanDays()), event);
                events.add(event);
            });

    @Test
    void t15BorrowReturnAndBorrowAgain() {
        books.addBook("B1", AVAILABLE);
        library.borrow("小林", STUDENT, "B1");
        assertEquals(BORROWED, books.stateOf("B1"));
        assertThrows(IllegalStateException.class, () -> library.borrow("吴老师", TEACHER, "B1"));
        assertEquals(BORROWED, books.stateOf("B1"));
        library.returnBook("B1");
        assertEquals(AVAILABLE, books.stateOf("B1"));
        library.borrow("吴老师", TEACHER, "B1");

        assertEquals(List.of(new BorrowRecord("小林", STUDENT, "B1", 14),
                new BorrowRecord("吴老师", TEACHER, "B1", 30)), books.records());
        assertEquals(List.of(new BorrowSucceededEvent("小林", STUDENT, "B1", 14),
                new BorrowSucceededEvent("吴老师", TEACHER, "B1", 30)), events);
    }

    @Test
    void t15RejectInvalidTransitionsWithoutSideEffects() {
        books.addBook("B1", AVAILABLE);
        books.addBook("B2", MAINTENANCE);
        assertThrows(IllegalStateException.class, () -> library.returnBook("B1"));
        assertThrows(IllegalStateException.class, () -> library.returnBook("B2"));
        assertThrows(IllegalStateException.class, () -> library.borrow("小林", STUDENT, "B2"));
        assertEquals(AVAILABLE, books.stateOf("B1"));
        assertEquals(MAINTENANCE, books.stateOf("B2"));
        assertTrue(books.records().isEmpty());
        assertTrue(events.isEmpty());
    }

    @Test
    void unavailableBookIsRejectedBeforeCalculatingLoanDays() {
        BorrowRule unexpectedRule = () -> {
            throw new AssertionError("Loan duration was requested for an unavailable book");
        };
        var service = new LibraryService(books, unexpectedRule, unexpectedRule, events::add);
        for (BookState state : List.of(BORROWED, MAINTENANCE)) {
            String bookId = state.name();
            books.addBook(bookId, state);
            assertThrows(IllegalStateException.class, () -> service.borrow("小林", STUDENT, bookId));
            assertEquals(state, books.stateOf(bookId));
        }
        assertTrue(books.records().isEmpty());
        assertTrue(events.isEmpty());
    }

    @Test
    void queueExecutesInOrderAndContinuesAfterRejection() {
        books.addBook("B1", AVAILABLE);
        CommandQueue queue = new CommandQueue();
        List<LibraryCommand> commands = List.of(
                new BorrowCommand(library, "小林", STUDENT, "B1"),
                new BorrowCommand(library, "小张", STUDENT, "B1"),
                new ReturnCommand(library, "B1"),
                new BorrowCommand(library, "吴老师", TEACHER, "B1"));
        commands.forEach(queue::enqueue);
        assertEquals(AVAILABLE, books.stateOf("B1"));
        assertTrue(books.records().isEmpty());
        assertTrue(events.isEmpty());

        var results = queue.executeAll();
        assertEquals(commands, results.stream().map(CommandQueue.Result::command).toList());
        assertEquals(List.of(true, false, true, true),
                results.stream().map(CommandQueue.Result::success).toList());
        assertTrue(results.get(1).message().contains("BORROWED"));
        assertEquals(BORROWED, books.stateOf("B1"));
        assertEquals(List.of(new BorrowRecord("小林", STUDENT, "B1", 14),
                new BorrowRecord("吴老师", TEACHER, "B1", 30)), books.records());
        assertEquals(List.of(new BorrowSucceededEvent("小林", STUDENT, "B1", 14),
                new BorrowSucceededEvent("吴老师", TEACHER, "B1", 30)), events);
        assertTrue(queue.executeAll().isEmpty());
    }

    @Test
    void borrowCommandCallsThroughBusinessInterfaceOnce() {
        books.addBook("B1", AVAILABLE);
        List<String> calls = new ArrayList<>();
        LibraryOperations proxy = (LibraryOperations) Proxy.newProxyInstance(
                LibraryOperations.class.getClassLoader(), new Class<?>[]{LibraryOperations.class},
                (self, method, args) -> {
                    calls.add(method.getName());
                    return method.invoke(library, args);
                });

        new BorrowCommand(proxy, "小林", STUDENT, "B1").execute();
        assertEquals(List.of("borrow"), calls);
        assertEquals(1, books.records().size());
        assertEquals(1, events.size());
    }
}
