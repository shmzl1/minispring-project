package edu.course.tests;

import edu.course.minispring.JdkProxyFactory;
import edu.course.minispring.annotation.Monitored;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JdkProxyFactoryTest {
    private final List<String> trace = new ArrayList<>();
    private final List<String> messages = new ArrayList<>();
    private final JdkProxyFactory proxies = new JdkProxyFactory(recordingLogger());

    @Test
    void t09EachCallRunsTheChainAndInvokesTheTargetOnce() {
        WorkTarget target = new InheritedWorkTarget(trace);
        Work proxy = (Work) proxies.wrapIfNeeded(target);

        assertTrue(Proxy.isProxyClass(proxy.getClass()));
        assertTrue(proxy.equals(proxy));
        assertEquals("done: first", proxy.perform("first"));
        assertEquals("done: second", proxy.perform("second"));
        List<String> oneCall = List.of("log-enter", "timer-start", "target", "timer-end", "log-exit");
        List<String> expected = new ArrayList<>(oneCall);
        expected.addAll(oneCall);
        assertEquals(expected, trace);
        assertEquals(2, target.calls);
        assertTrue(messages.get(2).matches("timer-end InheritedWorkTarget\\.perform \\d+ ns"));
    }

    @Test
    void t10OriginalExceptionEscapesAfterBothInterceptorsExit() {
        WorkTarget target = new WorkTarget(trace);
        RuntimeException original = new IllegalArgumentException("business failure");
        target.failure = original;
        Work proxy = (Work) proxies.wrapIfNeeded(target);

        assertSame(original, assertThrows(IllegalArgumentException.class, () -> proxy.perform("input")));
        assertEquals(List.of("log-enter", "timer-start", "target", "timer-end", "log-exit"), trace);
        assertEquals(1, target.calls);
    }

    @Test
    void methodWithoutImplementationAnnotationBypassesTheChain() {
        Work proxy = (Work) proxies.wrapIfNeeded(new WorkTarget(trace));

        assertEquals("plain result", proxy.plain());
        assertEquals(List.of("plain-target"), trace);

        Object plainBean = new Object();
        assertSame(plainBean, proxies.wrapIfNeeded(plainBean));
    }

    @Test
    void monitoredTargetWithoutAnInterfaceIsRejected() {
        var failure = assertThrows(IllegalStateException.class,
                () -> proxies.wrapIfNeeded(new NoInterfaceTarget()));
        assertTrue(failure.getMessage().contains(NoInterfaceTarget.class.getName()));
    }

    private Logger recordingLogger() {
        Logger logger = Logger.getAnonymousLogger();
        logger.setLevel(Level.INFO);
        logger.setUseParentHandlers(false);
        logger.addHandler(new Handler() {
            @Override
            public void publish(LogRecord record) {
                String message = record.getMessage();
                messages.add(message);
                trace.add(message.substring(0, message.indexOf(' ')));
            }

            @Override
            public void flush() {}

            @Override
            public void close() {}
        });
        return logger;
    }

    interface Work {
        String perform(String input);

        @Monitored
        String plain();
    }

    static class WorkTarget implements Work {
        private final List<String> trace;
        private int calls;
        private RuntimeException failure;

        WorkTarget(List<String> trace) {
            this.trace = trace;
        }

        @Override
        @Monitored
        public String perform(String input) {
            trace.add("target");
            calls++;
            if (failure != null) {
                throw failure;
            }
            return "done: " + input;
        }

        @Override
        public String plain() {
            trace.add("plain-target");
            return "plain result";
        }
    }

    static final class InheritedWorkTarget extends WorkTarget {
        InheritedWorkTarget(List<String> trace) {
            super(trace);
        }
    }

    static final class NoInterfaceTarget {
        @Monitored
        public void perform() {}
    }
}
