package edu.course.tests;

import edu.course.minispring.BeanDefinition;
import edu.course.minispring.DefaultScopedBeans;
import edu.course.minispring.ProxyFactory;
import edu.course.minispring.ScopeType;
import edu.course.minispring.annotation.Destroy;
import edu.course.minispring.annotation.Init;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.fail;

class ScopedBeansTest {
    private static final ProxyFactory NO_PROXY = target -> target;

    @Test
    void singletonReusesFinalReferenceAndDestroysTheTarget() {
        List<String> trace = new ArrayList<>();
        var definition = new BeanDefinition("service", LifecycleBean.class, ScopeType.SINGLETON);
        var finalReference = new Object();

        try (var scopes = new DefaultScopedBeans()) {
            Object first = scopes.get(definition, () -> new LifecycleBean("service", trace, false), target -> {
                trace.add("wrap service");
                assertEquals(List.of("construct service", "init service", "wrap service"), trace);
                return finalReference;
            });
            Object second = scopes.get(definition, () -> fail("Singleton was constructed twice"),
                    target -> fail("Singleton was wrapped twice"));

            assertSame(finalReference, first);
            assertSame(first, second);
        }

        assertEquals(List.of("construct service", "init service", "wrap service", "destroy service"), trace);
    }

    @Test
    void prototypeCreatesAndInitializesASeparateTargetForEachRequest() {
        List<String> trace = new ArrayList<>();
        var definition = new BeanDefinition("request", LifecycleBean.class, ScopeType.PROTOTYPE);

        try (var scopes = new DefaultScopedBeans()) {
            Object first = scopes.get(definition, () -> new LifecycleBean("first", trace, false), NO_PROXY);
            Object second = scopes.get(definition, () -> new LifecycleBean("second", trace, false), NO_PROXY);

            assertNotSame(first, second);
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
    void failedProxyCreationLeavesTheSingletonAvailableForRetry() {
        List<String> trace = new ArrayList<>();
        var definition = new BeanDefinition("retry", LifecycleBean.class, ScopeType.SINGLETON);
        var proxyFailure = new IllegalStateException("proxy failed");

        try (var scopes = new DefaultScopedBeans()) {
            var failure = assertThrows(IllegalStateException.class, () -> scopes.get(definition,
                    () -> new LifecycleBean("failed", trace, false), target -> { throw proxyFailure; }));
            assertSame(proxyFailure, failure);

            scopes.get(definition, () -> new LifecycleBean("recovered", trace, false), NO_PROXY);
        }

        assertEquals(List.of("construct failed", "init failed", "construct recovered", "init recovered",
                "destroy recovered"), trace);
    }

    static final class LifecycleBean {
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
