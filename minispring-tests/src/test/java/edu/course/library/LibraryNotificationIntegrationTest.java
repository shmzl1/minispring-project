package edu.course.library;

import edu.course.minispring.Context;
import edu.course.minispring.JdkProxyFactory;
import edu.course.minispring.MiniApplicationContext;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static edu.course.minispring.ScopeType.SINGLETON;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Isolated("Captures the default proxy factory logger")
class LibraryNotificationIntegrationTest {
    @ParameterizedTest(name = "T16/T18: synchronous borrow event and AOP with SMS={0}")
    @ValueSource(booleans = {false, true})
    void successfulBorrowNotifiesAfterSavingAndRejectedBorrowsSendNothing(boolean sms) {
        try (var context = new MiniApplicationContext()) {
            registerBeans(context, sms);
            context.start();
            var library = context.getBean(LibraryOperations.class);
            assertTrue(Proxy.isProxyClass(library.getClass()));
            assertSame(library, context.getBean("libraryService"));
            var repository = context.getBean(LibraryRepository.class);
            repository.addBook("B1", BookState.AVAILABLE);
            repository.addBook("B2", BookState.MAINTENANCE);

            BorrowerType borrowerType = sms ? BorrowerType.TEACHER : BorrowerType.STUDENT;
            int loanDays = sms ? 30 : 14;
            var expectedEvent = new BorrowSucceededEvent("reader-1", borrowerType, "B1", loanDays);
            var expectedRecord = new BorrowRecord("reader-1", borrowerType, "B1", loanDays);
            var audit = context.getBean(AuditListener.class);
            var publisher = context.getBean(DefaultBorrowEventPublisher.class);
            var trace = new ArrayList<String>();
            publisher.addListener(event -> {
                assertEquals(expectedEvent, event);
                assertEquals(List.of(expectedRecord), repository.records());
                assertEquals(BookState.BORROWED, repository.stateOf("B1"));
                trace.add("borrow-success");
            });
            publisher.addListener(context.getBean(NoticeListener.class));
            publisher.addListener(audit);

            var logger = Logger.getLogger(JdkProxyFactory.class.getName());
            Level originalLevel = logger.getLevel();
            Handler recorder = new BorrowTrace(trace);
            logger.addHandler(recorder);
            try {
                logger.setLevel(Level.INFO);
                library.borrow("reader-1", borrowerType, "B1");
                assertEquals(List.of("log-enter", "timer-start", "borrow-success", "timer-end", "log-exit"), trace);
            } finally {
                logger.removeHandler(recorder);
                logger.setLevel(originalLevel);
            }
            assertThrows(IllegalStateException.class, () -> library.borrow("reader-2", borrowerType, "B1"));
            assertThrows(IllegalStateException.class, () -> library.borrow("reader-2", borrowerType, "B2"));

            assertEquals(List.of(expectedRecord), repository.records());
            assertEquals(BookState.BORROWED, repository.stateOf("B1"));
            assertEquals(BookState.MAINTENANCE, repository.stateOf("B2"));
            assertEquals(List.of(expectedEvent), audit.events());
            String expectedMessage = "借阅成功：图书 B1，借期 %d 天".formatted(loanDays);
            if (sms) {
                assertEquals(List.of(new LegacySmsClient.TextMessage("reader-1", expectedMessage)),
                        context.getBean(LegacySmsClient.class).attempts());
            } else {
                assertEquals(List.of(new EmailNoticeSender.Email("reader-1", expectedMessage)),
                        context.getBean(EmailNoticeSender.class).sentEmails());
            }
        }
    }

    private static void registerBeans(Context context, boolean sms) {
        context.register("books", LibraryRepository.class, SINGLETON);
        context.register("studentBorrowRule", StudentBorrowRule.class, SINGLETON);
        context.register("teacherBorrowRule", TeacherBorrowRule.class, SINGLETON);
        context.register("libraryService", LibraryService.class, SINGLETON);
        context.register("borrowEventPublisher", DefaultBorrowEventPublisher.class, SINGLETON);
        context.register("noticeListener", NoticeListener.class, SINGLETON);
        context.register("auditListener", AuditListener.class, SINGLETON);
        if (sms) {
            context.register("smsClient", LegacySmsClient.class, SINGLETON);
            context.register("noticeSender", SmsNoticeAdapter.class, SINGLETON);
        } else {
            context.register("noticeSender", EmailNoticeSender.class, SINGLETON);
        }
    }

    private static final class BorrowTrace extends Handler {
        private final List<String> trace;

        BorrowTrace(List<String> trace) {
            this.trace = trace;
        }

        @Override
        public void publish(LogRecord record) {
            String[] fields = record.getMessage().split(" ", 3);
            if (fields.length >= 2 && fields[1].equals("LibraryService.borrow")) {
                trace.add(fields[0]);
            }
        }

        @Override
        public void flush() {}

        @Override
        public void close() {}
    }
}
