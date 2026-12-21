package edu.course.tests;

import edu.course.minispring.BeanDefinition;
import edu.course.minispring.DefaultScopedBeans;
import edu.course.minispring.JdkProxyFactory;
import edu.course.minispring.MiniApplicationContext;
import edu.course.minispring.ProxyFactory;
import edu.course.minispring.ScopeType;
import edu.course.minispring.annotation.Destroy;
import edu.course.minispring.annotation.Init;
import edu.course.minispring.annotation.Monitored;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

class ScopedBeansTest {
    private static final ProxyFactory NO_PROXY = target -> target;

    @Test
    void inheritedPublicCallbacksRunOnceForSingletonWithPackagePrivateBase() {
        PublicChild bean;
        try (var context = new MiniApplicationContext()) {
            context.register("child", PublicChild.class, ScopeType.SINGLETON);
            context.start();
            bean = context.getBean(PublicChild.class);
            assertSame(bean, context.getBean("child"));
            assertEquals(0, bean.destroyCalls);
        }
        assertAll(() -> assertEquals(1, bean.initCalls, "inherited @Init"),
                () -> assertEquals(1, bean.destroyCalls, "inherited @Destroy"));
    }

    @Test
    void singletonKeepsItsInjectedPrototypeAndCloseDestroysNeitherPrototype() {
        LifecycleProbe injected;
        LifecycleProbe separate;
        try (var context = new MiniApplicationContext()) {
            context.register("request", LifecycleProbe.class, ScopeType.PROTOTYPE);
            context.register("client", PrototypeClient.class, ScopeType.SINGLETON);
            context.start();
            PrototypeClient client = context.getBean(PrototypeClient.class);
            injected = client.request();
            separate = context.getBean(LifecycleProbe.class);
            assertNotSame(injected, separate);
            assertSame(injected, context.getBean(PrototypeClient.class).request());
            assertEquals(1, injected.initCalls);
            assertEquals(1, separate.initCalls);
        }
        assertEquals(0, injected.destroyCalls);
        assertEquals(0, separate.destroyCalls);
    }

    @Test
    void inheritedCallbacksAreCheckedForMultiplicityAndSignature() {
        try (var context = new MiniApplicationContext()) {
            context.register("multiple", ChildWithTwoInitializers.class, ScopeType.SINGLETON);
            context.register("invalid", ChildWithInvalidInitializer.class, ScopeType.SINGLETON);
            context.start();
            var multiple = assertThrows(IllegalStateException.class, () -> context.getBean("multiple"));
            assertTrue(multiple.getMessage().contains("Multiple @Init"));
            var invalid = assertThrows(IllegalStateException.class, () -> context.getBean("invalid"));
            assertTrue(invalid.getMessage().contains("public no-argument void instance method"));
        }
    }

    @Test
    void singletonCachesTheJdkProxyAndDestroysTheTarget() {
        List<String> trace = new ArrayList<>();
        var definition = new BeanDefinition("service", LifecycleBean.class, ScopeType.SINGLETON);
        var proxies = new JdkProxyFactory();

        try (var scopes = new DefaultScopedBeans()) {
            Object first = scopes.get(definition, () -> new LifecycleBean("service", trace, false), target -> {
                assertEquals(List.of("construct service", "init service"), trace);
                trace.add("wrap service");
                return proxies.wrapIfNeeded(target);
            });
            Object second = scopes.get(definition, () -> fail("Singleton was constructed twice"),
                    target -> fail("Singleton was wrapped twice"));

            assertTrue(Proxy.isProxyClass(first.getClass()));
            assertSame(first, second);
            assertEquals("service", ((BeanView) first).name());
        }

        assertEquals(List.of("construct service", "init service", "wrap service", "destroy service"), trace);
    }

    @Test
    void prototypeCreatesSeparateJdkProxiesAndInitializesEachTarget() {
        List<String> trace = new ArrayList<>();
        var definition = new BeanDefinition("request", LifecycleBean.class, ScopeType.PROTOTYPE);
        var proxies = new JdkProxyFactory();

        try (var scopes = new DefaultScopedBeans()) {
            Object first = scopes.get(definition, () -> new LifecycleBean("first", trace, false), proxies);
            Object second = scopes.get(definition, () -> new LifecycleBean("second", trace, false), proxies);

            assertTrue(Proxy.isProxyClass(first.getClass()));
            assertTrue(Proxy.isProxyClass(second.getClass()));
            assertNotSame(first, second);
            assertEquals("first", ((BeanView) first).name());
            assertEquals("second", ((BeanView) second).name());
        }

        assertEquals(List.of("construct first", "init first", "construct second", "init second"), trace);
    }

    @Test
    void closeDestroysAfterNestedCreationInReverseOrderAndContinuesOnFailure() {
        List<String> trace = new ArrayList<>();
        var dependency = new BeanDefinition("dependency", LifecycleBean.class, ScopeType.SINGLETON);
        var service = new BeanDefinition("service", LifecycleBean.class, ScopeType.SINGLETON);
        var scopes = new DefaultScopedBeans();

        scopes.get(service, () -> {
            scopes.get(dependency, () -> new LifecycleBean("dependency", trace, false), NO_PROXY);
            return new LifecycleBean("service", trace, true);
        }, NO_PROXY);

        var failure = assertThrows(IllegalStateException.class, scopes::close);
        assertEquals("destroy service failed", failure.getCause().getCause().getMessage());
        scopes.close();
        assertThrows(IllegalStateException.class,
                () -> scopes.get(service, () -> fail("Scopes are closed"), NO_PROXY));
        assertEquals(List.of("construct dependency", "init dependency", "construct service", "init service",
                "destroy service", "destroy dependency"), trace);
    }

    @Test
    void failedInitializationSkipsProxyAndAllowsRetry() {
        List<String> trace = new ArrayList<>();
        var definition = new BeanDefinition("retry", RetriedBean.class, ScopeType.SINGLETON);

        try (var scopes = new DefaultScopedBeans()) {
            var failure = assertThrows(IllegalStateException.class, () -> scopes.get(definition,
                    () -> new RetriedBean(trace, true), target -> fail("Failed bean was wrapped")));
            assertEquals("init failed", failure.getCause().getMessage());

            Object recovered = scopes.get(definition, () -> new RetriedBean(trace, false), NO_PROXY);
            assertSame(recovered, scopes.get(definition, () -> fail("Recovered singleton was rebuilt"), NO_PROXY));
        }

        assertEquals(List.of("init failed", "init recovered", "destroy recovered"), trace);
    }

    @Test
    void failedProxyCreationPreservesTheFailureAndAllowsRetryEvenIfCleanupFails() {
        List<String> trace = new ArrayList<>();
        var definition = new BeanDefinition("retry", LifecycleBean.class, ScopeType.SINGLETON);
        var proxyFailure = new IllegalStateException("proxy failed");

        try (var scopes = new DefaultScopedBeans()) {
            var failure = assertThrows(IllegalStateException.class, () -> scopes.get(definition,
                    () -> new LifecycleBean("unexposed", trace, true), target -> { throw proxyFailure; }));
            assertSame(proxyFailure, failure);
            assertEquals(1, failure.getSuppressed().length);
            assertEquals("destroy unexposed failed", failure.getSuppressed()[0].getCause().getMessage());

            scopes.get(definition, () -> new LifecycleBean("recovered", trace, false), NO_PROXY);
        }

        assertEquals(List.of("construct unexposed", "init unexposed", "destroy unexposed", "construct recovered",
                "init recovered", "destroy recovered"), trace);
    }

    @Test
    void realProxyRejectionDestroysTheInitializedSingletonExactlyOnce() {
        List<String> trace = new ArrayList<>();
        var definition = new BeanDefinition("invalidProxy", InvalidProxyBean.class, ScopeType.SINGLETON);

        try (var scopes = new DefaultScopedBeans()) {
            var failure = assertThrows(IllegalStateException.class,
                    () -> scopes.get(definition, () -> new InvalidProxyBean(trace), new JdkProxyFactory()));

            assertTrue(failure.getMessage().contains("must implement an interface"));
            assertEquals(List.of("init", "destroy"), trace);
        }

        assertEquals(List.of("init", "destroy"), trace);
    }

    @Test
    void closingDuringInitializationDestroysThePendingBeanAndRejectsTheLookup() {
        List<String> trace = new ArrayList<>();
        var definition = new BeanDefinition("closesOnInit", ClosingBean.class, ScopeType.SINGLETON);

        try (var scopes = new DefaultScopedBeans()) {
            var failure = assertThrows(IllegalStateException.class, () -> scopes.get(definition,
                    () -> new ClosingBean(scopes, trace), target -> fail("Closed scopes must skip proxy creation")));

            assertEquals("Bean scopes are closed", failure.getMessage());
            assertEquals(List.of("init", "destroy"), trace);
            assertThrows(IllegalStateException.class,
                    () -> scopes.get(definition, () -> fail("Closed scopes must skip construction"), NO_PROXY));
        }

        assertEquals(List.of("init", "destroy"), trace);
    }

    @Test
    void privateInitializerIsReportedAsInvalid() {
        var definition = new BeanDefinition("badInit", PrivateInitializer.class, ScopeType.PROTOTYPE);
        try (var scopes = new DefaultScopedBeans()) {
            var failure = assertThrows(IllegalStateException.class,
                    () -> scopes.get(definition, PrivateInitializer::new, NO_PROXY));
            assertTrue(failure.getMessage().contains("@Init callback for bean 'badInit' must be public"));
        }
    }

    @Test
    void nonPublicDestroyerIsReportedBeforeInitialization() {
        var definition = new BeanDefinition("badDestroy", ProtectedDestroyer.class, ScopeType.SINGLETON);
        try (var scopes = new DefaultScopedBeans()) {
            var failure = assertThrows(IllegalStateException.class,
                    () -> scopes.get(definition, ProtectedDestroyer::new, NO_PROXY));
            assertTrue(failure.getMessage().contains("@Destroy callback for bean 'badDestroy' must be public"));
        }
    }

    static class LifecycleProbe {
        int initCalls;
        int destroyCalls;

        public LifecycleProbe() {}

        @Init
        public void initialize() {
            initCalls++;
        }

        @Destroy
        public void destroy() {
            destroyCalls++;
        }
    }

    public static final class PublicChild extends LifecycleProbe {}

    public static final class ChildWithTwoInitializers extends LifecycleProbe {
        @Init
        public void prepare() {
            fail("The conflicting callbacks must be detected before execution");
        }
    }

    static class InvalidInitializer {
        @Init
        public void initialize(String argument) {
            fail("A callback with parameters must not run");
        }
    }

    public static final class ChildWithInvalidInitializer extends InvalidInitializer {}

    public record PrototypeClient(LifecycleProbe request) {}

    record InvalidProxyBean(List<String> trace) {
        @Init
        public void initialize() {
            trace.add("init");
        }

        @Monitored
        public void work() {}

        @Destroy
        public void destroy() {
            trace.add("destroy");
        }
    }

    record ClosingBean(DefaultScopedBeans scopes, List<String> trace) {
        @Init
        public void initialize() {
            trace.add("init");
            scopes.close();
        }

        @Destroy
        public void destroy() {
            trace.add("destroy");
        }
    }

    static final class PrivateInitializer {
        @Init
        private void initialize() {
            fail("A private lifecycle callback must not run");
        }
    }

    static final class ProtectedDestroyer {
        @Init
        public void initialize() {
            fail("Invalid cleanup should be detected before initialization");
        }

        @Destroy
        protected void destroy() {
            fail("A protected lifecycle callback must not run");
        }
    }

    public interface BeanView {
        String name();
    }

    static final class LifecycleBean implements BeanView {
        private final String name;
        private final List<String> trace;
        private final boolean failOnDestroy;

        LifecycleBean(String name, List<String> trace, boolean failOnDestroy) {
            this.name = name;
            this.trace = trace;
            this.failOnDestroy = failOnDestroy;
            trace.add("construct " + name);
        }

        @Init
        public void initialize() {
            trace.add("init " + name);
        }

        @Override
        @Monitored
        public String name() {
            return name;
        }

        @Destroy
        public void destroy() {
            trace.add("destroy " + name);
            if (failOnDestroy) {
                throw new IllegalStateException("destroy " + name + " failed");
            }
        }
    }

    static final class RetriedBean {
        private final List<String> trace;
        private final boolean failOnInit;

        RetriedBean(List<String> trace, boolean failOnInit) {
            this.trace = trace;
            this.failOnInit = failOnInit;
        }

        @Init
        public void initialize() {
            if (failOnInit) {
                trace.add("init failed");
                throw new IllegalStateException("init failed");
            }
            trace.add("init recovered");
        }

        @Destroy
        public void destroy() {
            trace.add(failOnInit ? "destroy failed" : "destroy recovered");
        }
    }
}
