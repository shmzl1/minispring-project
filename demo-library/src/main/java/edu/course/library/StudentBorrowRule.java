package edu.course.library;

import edu.course.minispring.annotation.Component;

@Component
public final class StudentBorrowRule implements BorrowRule {
    @Override
    public int loanDays() {
        return 14;
    }
}
