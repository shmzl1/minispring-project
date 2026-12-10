package edu.course.tests;

import edu.course.minispring.BeanAccessStats;
import edu.course.minispring.BeanFactory;
import edu.course.minispring.Context;
import edu.course.minispring.JdkProxyFactory;
import edu.course.minispring.MetricsBeanFactory;
import edu.course.minispring.ProxyFactory;
import edu.course.minispring.ScopeType;
import edu.course.minispring.ScopedBeans;
import edu.course.venue.EmailNoticeSender;
import edu.course.venue.NoticeSender;
import edu.course.venue.VenueDemo;
import edu.course.venue.VenueOperations;
import edu.course.venue.VenueService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@EnabledIf(value = "containerIsAvailable", disabledReason = "Requires the container and scope implementations")
class VenueContainerIntegrationTest {
    private static final String CONTEXT = "edu.course.minispring.MiniApplicationContext";
    private static final String SCOPES = "edu.course.minispring.DefaultScopedBeans";

    @Test
    void t11AndT13ExternalLookupInjectsAProxyAndCountsOnlyTheOuterRequest() throws ReflectiveOperationException {
        try (Context context = newContext()) {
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
    void t13PrototypeLookupsCountSeparatelyAndKeepDistinctProxies() throws ReflectiveOperationException {
        try (Context context = newContext()) {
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
    void t14UsesQualifiedEmailAndReturnsTheSameSingletonProxy() throws ReflectiveOperationException {
        var output = new ByteArrayOutputStream();
        PrintStream original = System.out;
        try (Context context = newContext(); var capture = new PrintStream(output, true, StandardCharsets.UTF_8)) {
            VenueDemo.registerBeans(context);
            context.register("alternativeNotice", UnexpectedNotice.class, ScopeType.SINGLETON);
            context.register("venueClient", VenueClient.class, ScopeType.SINGLETON);
            context.start();

            VenueOperations venue = context.getBean(VenueClient.class).venue;
            assertTrue(Proxy.isProxyClass(venue.getClass()));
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
            assertEquals(List.of("模拟邮件发送给 小林：" + receipt),
                    output.toString(StandardCharsets.UTF_8).lines().toList());
            assertEquals(new BeanAccessStats(2, 2, 0), context.getBeanAccessStats());
        }
    }

    static boolean containerIsAvailable() {
        try {
            ClassLoader loader = VenueContainerIntegrationTest.class.getClassLoader();
            Class.forName(CONTEXT, false, loader);
            Class.forName(SCOPES, false, loader);
            return true;
        } catch (ClassNotFoundException missingDependency) {
            return false;
        }
    }

    private static Context newContext() throws ReflectiveOperationException {
        // Each feature branch builds from the shared contracts. Use the real implementations when both are present.
        ScopedBeans scopes = Class.forName(SCOPES).asSubclass(ScopedBeans.class).getConstructor().newInstance();
        var constructor = Class.forName(CONTEXT).asSubclass(Context.class)
                .getConstructor(ScopedBeans.class, ProxyFactory.class, Function.class, Function.class);
        Function<BeanFactory, MetricsBeanFactory> decorate = MetricsBeanFactory::new;
        Function<MetricsBeanFactory, BeanAccessStats> snapshot = MetricsBeanFactory::getBeanAccessStats;
        return constructor.newInstance(scopes, new JdkProxyFactory(), decorate, snapshot);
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
