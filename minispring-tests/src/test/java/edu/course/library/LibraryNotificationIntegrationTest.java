package edu.course.library;

import edu.course.minispring.BeanAccessStats;
import edu.course.minispring.BeanFactory;
import edu.course.minispring.Context;
import edu.course.minispring.DefaultScopedBeans;
import edu.course.minispring.JdkProxyFactory;
import edu.course.minispring.MetricsBeanFactory;
import edu.course.minispring.ProxyFactory;
import edu.course.minispring.ScopedBeans;
import org.junit.jupiter.api.condition.EnabledIf;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.function.Function;

import static edu.course.minispring.ScopeType.SINGLETON;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@EnabledIf(value = "dependenciesAvailable", disabledReason = "Requires A's context and D's library workflow")
class LibraryNotificationIntegrationTest {
    private static final String CONTEXT_TYPE = "edu.course.minispring.MiniApplicationContext";

    @ParameterizedTest(name = "T16 with SMS={0}")
    @ValueSource(booleans = {false, true})
    void successfulBorrowNotifiesAfterSavingAndRejectedBorrowsSendNothing(boolean sms) throws ReflectiveOperationException {
        try (Context context = newContext()) {
            Class<?> repositoryType = registerBeans(context, sms);
            context.start();

            var library = context.getBean(LibraryOperations.class);
            assertTrue(Proxy.isProxyClass(library.getClass()));
            assertSame(library, context.getBean("libraryService"));
            var repository = context.getBean(repositoryType);
            var bookState = libraryClass("BookState");
            Object available = bookState.getField("AVAILABLE").get(null);
            Object maintenance = bookState.getField("MAINTENANCE").get(null);
            var addBook = repositoryType.getMethod("addBook", String.class, bookState);
            addBook.invoke(repository, "B1", available);
            addBook.invoke(repository, "B2", maintenance);
            var records = repositoryType.getMethod("records");
            var stateOf = repositoryType.getMethod("stateOf", String.class);

            BorrowerType borrowerType = sms ? BorrowerType.TEACHER : BorrowerType.STUDENT;
            int loanDays = sms ? 30 : 14;
            var expectedEvent = new BorrowSucceededEvent("reader-1", borrowerType, "B1", loanDays);
            var expectedRecord = libraryClass("BorrowRecord")
                    .getConstructor(String.class, BorrowerType.class, String.class, int.class)
                    .newInstance("reader-1", borrowerType, "B1", loanDays);
            var audit = context.getBean(AuditListener.class);
            var publisher = context.getBean(DefaultBorrowEventPublisher.class);
            publisher.addListener(event -> {
                assertEquals(expectedEvent, event);
                assertEquals(List.of(expectedRecord), assertDoesNotThrow(() -> records.invoke(repository)));
            });
            publisher.addListener(context.getBean(NoticeListener.class));
            publisher.addListener(audit);

            library.borrow("reader-1", borrowerType, "B1");
            assertThrows(IllegalStateException.class, () -> library.borrow("reader-2", borrowerType, "B1"));
            assertThrows(IllegalStateException.class, () -> library.borrow("reader-2", borrowerType, "B2"));

            assertEquals(List.of(expectedRecord), records.invoke(repository));
            assertEquals(bookState.getField("BORROWED").get(null), stateOf.invoke(repository, "B1"));
            assertEquals(maintenance, stateOf.invoke(repository, "B2"));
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

    static boolean dependenciesAvailable() {
        try {
            ClassLoader loader = LibraryNotificationIntegrationTest.class.getClassLoader();
            Class.forName(CONTEXT_TYPE, false, loader);
            Class.forName(LibraryOperations.class.getPackageName() + ".LibraryService", false, loader);
            return true;
        } catch (ClassNotFoundException missingDependency) {
            return false;
        }
    }

    private static Class<?> registerBeans(Context context, boolean sms) throws ClassNotFoundException {
        Class<?> repositoryType = libraryClass("LibraryRepository");
        context.register("books", repositoryType, SINGLETON);
        context.register("studentBorrowRule", libraryClass("StudentBorrowRule"), SINGLETON);
        context.register("teacherBorrowRule", libraryClass("TeacherBorrowRule"), SINGLETON);
        context.register("libraryService", libraryClass("LibraryService"), SINGLETON);
        context.register("borrowEventPublisher", DefaultBorrowEventPublisher.class, SINGLETON);
        context.register("noticeListener", NoticeListener.class, SINGLETON);
        context.register("auditListener", AuditListener.class, SINGLETON);
        if (sms) {
            context.register("smsClient", LegacySmsClient.class, SINGLETON);
            context.register("noticeSender", SmsNoticeAdapter.class, SINGLETON);
        } else {
            context.register("noticeSender", EmailNoticeSender.class, SINGLETON);
        }
        return repositoryType;
    }

    private static Class<?> libraryClass(String name) throws ClassNotFoundException {
        return Class.forName(LibraryOperations.class.getPackageName() + "." + name);
    }

    private static Context newContext() throws ReflectiveOperationException {
        var constructor = Class.forName(CONTEXT_TYPE).asSubclass(Context.class)
                .getConstructor(ScopedBeans.class, ProxyFactory.class, Function.class, Function.class);
        Function<BeanFactory, MetricsBeanFactory> decorate = MetricsBeanFactory::new;
        Function<MetricsBeanFactory, BeanAccessStats> snapshot = MetricsBeanFactory::getBeanAccessStats;
        return constructor.newInstance(new DefaultScopedBeans(), new JdkProxyFactory(), decorate, snapshot);
    }
}
