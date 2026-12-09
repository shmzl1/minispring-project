package edu.course.tests;

import edu.course.minispring.MiniApplicationContext;
import edu.course.tests.components.Greeting;
import edu.course.tests.components.TextSource;
import edu.course.tests.components.nested.ScannedGreeting;
import edu.course.tests.discovery.DiscoveryProbe;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;

import static edu.course.minispring.ScopeType.SINGLETON;
import static org.junit.jupiter.api.Assertions.*;

public class ComponentScanningTest {
    private static final String PACKAGE = "edu.course.tests.components";

    public record Client(Greeting greeting) {}
    public record RequestsImplementation(ScannedGreeting greeting) {}

    @Test
    void scanAndStartLeaveClassInitializationUntilFirstLookup() {
        try (var ctx = new ContainerTestComponents().context) {
            ctx.scan("edu.course.tests.discovery");
            ctx.start();
            assertFalse(DiscoveryProbe.initialized);
            assertInstanceOf(DiscoveryProbe.URLStore.class, ctx.getBean("uRLStore"));
            assertTrue(DiscoveryProbe.initialized);
        }
    }

    @Test
    void scannedAndExplicitDefinitionsShareInjectionInitializationAndExposedProxy() {
        ContainerTestComponents scanned = new ContainerTestComponents();
        ContainerTestComponents explicit = new ContainerTestComponents();
        try (var fromScan = scanned.context; var fromRegister = explicit.context) {
            fromScan.scan(PACKAGE);
            fromRegister.register("textSource", TextSource.class, SINGLETON);
            fromRegister.register("scannedGreeting", ScannedGreeting.class, SINGLETON);
            for (MiniApplicationContext context : new MiniApplicationContext[]{fromScan, fromRegister}) {
                context.register("client", Client.class, SINGLETON);
                context.register("requestsImplementation", RequestsImplementation.class, SINGLETON);
                context.start();
            }
            assertEquals(0, scanned.creations);
            assertEquals(0, explicit.creations);
            for (MiniApplicationContext context : new MiniApplicationContext[]{fromScan, fromRegister}) {
                Greeting injected = context.getBean(Client.class).greeting();
                assertTrue(Proxy.isProxyClass(injected.getClass()));
                assertSame(injected, context.getBean("scannedGreeting"));
                assertSame(injected, context.getBean(Greeting.class));
                assertEquals("hello:1", injected.greet());
                assertThrows(RuntimeException.class, () -> context.getBean(ScannedGreeting.class));
                assertThrows(RuntimeException.class, () -> context.getBean(RequestsImplementation.class));
            }
        }
    }

    @Test
    void onlyDirectlyAnnotatedConcreteClassesAreRegistered() {
        try (var ctx = new ContainerTestComponents().context) {
            ctx.scan(PACKAGE);
            ctx.start();
            assertInstanceOf(TextSource.class, ctx.getBean("textSource"));
            for (String name : new String[]{"unmarkedSource", "abstractSource", "greeting"}) {
                RuntimeException error = assertThrows(RuntimeException.class, () -> ctx.getBean(name));
                assertTrue(error.getMessage().contains(name), error::getMessage);
            }
        }
    }

    @Test
    void mixedDefinitionSourcesRejectDuplicateNamesInEitherOrder() {
        try (var ctx = new ContainerTestComponents().context) {
            ctx.register("scannedGreeting", TextSource.class, SINGLETON);
            assertThrows(RuntimeException.class, () -> ctx.scan(PACKAGE));
            ctx.start();
            assertInstanceOf(TextSource.class, ctx.getBean("scannedGreeting"));
            assertThrows(RuntimeException.class, () -> ctx.getBean("textSource"));
        }
        try (var ctx = new ContainerTestComponents().context) {
            ctx.scan(PACKAGE);
            assertThrows(RuntimeException.class, () -> ctx.register("textSource", Object.class, SINGLETON));
            ctx.start();
            assertInstanceOf(TextSource.class, ctx.getBean("textSource"));
        }
    }
}
