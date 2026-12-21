package edu.course.tests;

import edu.course.minispring.BeanAccessStats;
import edu.course.minispring.Context;
import edu.course.minispring.DefaultScopedBeans;
import edu.course.minispring.JdkProxyFactory;
import edu.course.minispring.MetricsBeanFactory;
import edu.course.minispring.MiniApplicationContext;
import edu.course.minispring.ScopeType;
import edu.course.venue.EmailNoticeSender;
import edu.course.venue.NoticeSender;
import edu.course.venue.VenueDemo;
import edu.course.venue.VenueOperations;
import edu.course.venue.VenueService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VenueContainerIntegrationTest {
    @Test
    void t11AndT13ExternalLookupInjectsAProxyAndCountsOnlyTheOuterRequest() {
        try (Context context = new MiniApplicationContext()) {
            VenueDemo.registerBeans(context);
            context.register("venueClient", VenueClient.class, ScopeType.SINGLETON);
            assertThrows(IllegalStateException.class, () -> context.getBean(VenueClient.class));
            assertEquals(new BeanAccessStats(1, 0, 1), context.getBeanAccessStats());
            context.start();

            VenueClient client = context.getBean(VenueClient.class);
            assertEquals(new BeanAccessStats(2, 1, 1), context.getBeanAccessStats());
            assertTrue(Proxy.isProxyClass(client.venue.getClass()));
            assertSame(client.venue, context.getBean(VenueOperations.class));
            var failure = assertThrows(IllegalStateException.class, () -> context.getBean(VenueService.class));
            assertTrue(failure.getMessage().contains(VenueService.class.getName()));
            assertEquals(new BeanAccessStats(4, 2, 2), context.getBeanAccessStats());
        }
    }

    @Test
    void t13PrototypeLookupsCountSeparatelyAndKeepDistinctProxies() {
        try (Context context = new MiniApplicationContext()) {
            context.register("emailNotice", EmailNoticeSender.class, ScopeType.SINGLETON);
            context.register("venue", VenueService.class, ScopeType.PROTOTYPE);
            context.start();

            Object first = context.getBean("venue");
            VenueOperations second = context.getBean(VenueOperations.class);

            assertTrue(Proxy.isProxyClass(first.getClass()));
            assertTrue(Proxy.isProxyClass(second.getClass()));
            assertNotSame(first, second);
            assertEquals(new BeanAccessStats(2, 2, 0), context.getBeanAccessStats());
        }
    }

    @Test
    @ResourceLock(Resources.SYSTEM_OUT)
    void t14V01V02QualifiedEmailAndSingletonProxyRunOnce() {
        var output = new ByteArrayOutputStream();
        PrintStream original = System.out;
        List<String> trace = new ArrayList<>();
        var proxies = new JdkProxyFactory(venueLogger(trace));
        try (Context context = new MiniApplicationContext(new DefaultScopedBeans(), proxies,
                MetricsBeanFactory::new, MetricsBeanFactory::getBeanAccessStats);
             var capture = new PrintStream(output, true, StandardCharsets.UTF_8)) {
            VenueDemo.registerBeans(context);
            context.register("alternativeNotice", UnexpectedNotice.class, ScopeType.SINGLETON);
            context.register("venueClient", VenueClient.class, ScopeType.SINGLETON);
            context.start();

            VenueOperations venue = context.getBean(VenueOperations.class);
            VenueOperations again = context.getBean(VenueOperations.class);
            assertSame(venue, again);
            assertEquals(new BeanAccessStats(2, 2, 0), context.getBeanAccessStats());
            assertTrue(Proxy.isProxyClass(venue.getClass()));
            assertSame(venue, context.getBean(VenueClient.class).venue);
            assertSame(venue, context.getBean("venueService"));

            System.setOut(capture);
            String receipt;
            try {
                receipt = venue.reserve("A-801", "教学楼 201", "小林");
            } finally {
                System.setOut(original);
            }
            assertEquals("场地已登记:A-801:教学楼 201", receipt);
            assertEquals(1, venue.getRegisteredCount());
            assertEquals(List.of("log-enter", "timer-start", "timer-end", "log-exit"), trace);
            assertEquals(List.of("模拟邮件发送给 小林：" + receipt),
                    output.toString(StandardCharsets.UTF_8).lines().toList());
            assertEquals(new BeanAccessStats(4, 4, 0), context.getBeanAccessStats());
        }
    }

    private static Logger venueLogger(List<String> trace) {
        Logger logger = Logger.getAnonymousLogger();
        logger.setUseParentHandlers(false);
        logger.setLevel(Level.ALL);
        logger.addHandler(new Handler() {
            @Override
            public void publish(LogRecord record) {
                String[] fields = record.getMessage().split(" ");
                assertEquals("VenueService.reserve", fields[1]);
                trace.add(fields[0]);
            }

            @Override
            public void flush() {}

            @Override
            public void close() {}
        });
        return logger;
    }

    public static final class VenueClient {
        private final VenueOperations venue;

        public VenueClient(VenueOperations venue) {
            this.venue = venue;
        }
    }

    public static final class UnexpectedNotice implements NoticeSender {
        @Override
        public void send(String recipient, String message) {
            throw new AssertionError("The explicitly qualified email sender should receive the notice");
        }
    }
}
