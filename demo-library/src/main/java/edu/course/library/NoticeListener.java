package edu.course.library;

import java.util.Objects;

public final class NoticeListener implements BorrowEventListener {
    private final NoticeSender sender;

    public NoticeListener(NoticeSender sender) {
        this.sender = Objects.requireNonNull(sender, "Notice sender");
    }

    @Override
    public void onBorrowSucceeded(BorrowSucceededEvent event) {
        String message = "借阅成功：图书 %s，借期 %d 天".formatted(event.bookId(), event.loanDays());
        sender.send(event.borrowerId(), message);
    }
}
