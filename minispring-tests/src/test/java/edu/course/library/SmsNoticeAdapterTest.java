package edu.course.library;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SmsNoticeAdapterTest {
    @Test
    void notificationChannelCanSwitchToSmsWithOneCallAndTheFullMessage() {
        var client = new LegacySmsClient();
        var publisher = new DefaultBorrowEventPublisher();
        var audit = new AuditListener();
        publisher.addListener(new NoticeListener(new SmsNoticeAdapter(client)));
        publisher.addListener(audit);
        var event = new BorrowSucceededEvent("teacher-2", BorrowerType.TEACHER, "BOOK-9", 30);

        publisher.publish(event);

        assertEquals(List.of(new LegacySmsClient.TextMessage("teacher-2", "借阅成功：图书 BOOK-9，借期 30 天")),
                client.attempts());
        assertEquals(List.of(event), audit.events());
    }

    @Test
    void rejectedSmsBecomesAnExplicitNotificationFailure() {
        var client = new LegacySmsClient(false);
        var adapter = new SmsNoticeAdapter(client);
        String text = "借阅成功：图书 BOOK-1，借期 14 天";

        var failure = assertThrows(NoticeDeliveryException.class, () -> adapter.send("student-1", text));

        assertTrue(failure.getMessage().contains("student-1"));
        assertEquals(List.of(new LegacySmsClient.TextMessage("student-1", text)), client.attempts());
    }
}
