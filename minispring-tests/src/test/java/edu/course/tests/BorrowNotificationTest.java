package edu.course.tests;

import edu.course.library.AuditListener;
import edu.course.library.BorrowSucceededEvent;
import edu.course.library.BorrowerType;
import edu.course.library.DefaultBorrowEventPublisher;
import edu.course.library.EmailNoticeSender;
import edu.course.library.NoticeDeliveryException;
import edu.course.library.NoticeListener;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

@Isolated("Changes the JVM formatting locale")
class BorrowNotificationTest {
    private static final BorrowSucceededEvent EVENT =
            new BorrowSucceededEvent("student-1", BorrowerType.STUDENT, "BOOK-1", 14);

    @Test
    void successfulEventNotifiesAndAuditsSynchronously() {
        var sender = new EmailNoticeSender();
        var audit = new AuditListener();
        var publisher = new DefaultBorrowEventPublisher();
        publisher.addListener(new NoticeListener(sender));
        publisher.addListener(audit);

        publisher.publish(EVENT);

        assertEquals(List.of(new EmailNoticeSender.Email("student-1", "借阅成功：图书 BOOK-1，借期 14 天")),
                sender.sentEmails());
        assertEquals(List.of(EVENT), audit.events());
    }

    @Test
    void loanDaysUseAsciiDigitsWithArabicFormattingLocale() {
        Locale previous = Locale.getDefault(Locale.Category.FORMAT);
        try {
            Locale.setDefault(Locale.Category.FORMAT, Locale.forLanguageTag("ar-EG"));
            var sender = new EmailNoticeSender();
            new NoticeListener(sender).onBorrowSucceeded(EVENT);

            assertEquals(List.of(new EmailNoticeSender.Email("student-1", "借阅成功：图书 BOOK-1，借期 14 天")),
                    sender.sentEmails());
        } finally {
            Locale.setDefault(Locale.Category.FORMAT, previous);
        }
    }

    @Test
    void failedNotificationStillAllowsAuditAndReportsTheFailure() {
        var failure = new NoticeDeliveryException("Notification failed");
        var audit = new AuditListener();
        var publisher = new DefaultBorrowEventPublisher();
        publisher.addListener(new NoticeListener((recipient, message) -> { throw failure; }));
        publisher.addListener(audit);

        assertSame(failure, assertThrows(NoticeDeliveryException.class, () -> publisher.publish(EVENT)));
        assertEquals(List.of(EVENT), audit.events());
    }
}
