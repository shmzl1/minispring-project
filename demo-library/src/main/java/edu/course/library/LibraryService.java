package edu.course.library;

import edu.course.minispring.annotation.Component;
import edu.course.minispring.annotation.Qualifier;
import java.util.Objects;

@Component
public final class LibraryService extends BorrowWorkflow {
    private final BorrowEventPublisher publisher;

    public LibraryService(LibraryRepository repository,
                          @Qualifier("studentBorrowRule") BorrowRule student,
                          @Qualifier("teacherBorrowRule") BorrowRule teacher,
                          BorrowEventPublisher publisher) {
        super(repository, student, teacher);
        this.publisher = Objects.requireNonNull(publisher);
    }

    @Override
    protected void afterSuccess(BorrowRecord record) {
        publisher.publish(new BorrowSucceededEvent(record.borrowerId(), record.borrowerType(),
                record.bookId(), record.loanDays()));
    }
}
