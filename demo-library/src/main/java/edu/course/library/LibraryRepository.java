package edu.course.library;

import edu.course.minispring.annotation.Component;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Component
public final class LibraryRepository {
    private final Map<String, BookState> books = new HashMap<>();
    private final List<BorrowRecord> records = new ArrayList<>();

    public void addBook(String bookId, BookState initialState) {
        if (bookId == null || bookId.isBlank()) {
            throw new IllegalArgumentException("图书编号不能为空");
        }
        if (books.putIfAbsent(bookId, Objects.requireNonNull(initialState)) != null) {
            throw new IllegalArgumentException("图书已登记：" + bookId);
        }
    }

    public BookState stateOf(String bookId) {
        BookState state = books.get(bookId);
        if (state == null) {
            throw new IllegalArgumentException("未登记的图书：" + bookId);
        }
        return state;
    }

    void saveBorrowing(BorrowRecord record) {
        String bookId = record.bookId();
        books.put(bookId, stateOf(bookId).borrow());
        records.add(record);
    }

    void returnBook(String bookId) {
        books.put(bookId, stateOf(bookId).returnBook());
    }

    public List<BorrowRecord> records() {
        return List.copyOf(records);
    }
}
