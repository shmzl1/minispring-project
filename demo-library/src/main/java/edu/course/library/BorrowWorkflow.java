package edu.course.library;

import edu.course.minispring.annotation.Monitored;
import java.util.Map;
import java.util.Objects;

public abstract class BorrowWorkflow implements LibraryOperations {
    private final LibraryRepository repository;
    private final Map<BorrowerType, BorrowRule> rules;

    protected BorrowWorkflow(LibraryRepository repository, BorrowRule student, BorrowRule teacher) {
        this.repository = Objects.requireNonNull(repository);
        rules = Map.of(BorrowerType.STUDENT, student, BorrowerType.TEACHER, teacher);
    }

    /** 先由当前状态决定能否借出，再计算借期并保存记录，最后执行借阅成功回调。 */
    @Override
    @Monitored
    public final void borrow(String borrowerId, BorrowerType borrowerType, String bookId) {
        if (borrowerId == null || borrowerId.isBlank() || borrowerType == null) {
            throw new IllegalArgumentException("借阅人编号和身份不能为空");
        }
        BookState nextState = repository.stateOf(bookId).borrow();
        int days = rules.get(borrowerType).loanDays();
        BorrowRecord record = new BorrowRecord(borrowerId, borrowerType, bookId, days);
        repository.saveBorrowing(record, nextState);
        afterSuccess(record);
    }

    protected abstract void afterSuccess(BorrowRecord record);

    @Override
    public final void returnBook(String bookId) {
        repository.returnBook(bookId);
    }
}
