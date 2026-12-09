package edu.course.library;

import edu.course.minispring.annotation.Component;

@Component
public final class TeacherBorrowRule implements BorrowRule {
    @Override
    public int loanDays() {
        return 30;
    }
}
