package edu.course.tests;

import edu.course.minispring.BeanAccessStats;
import edu.course.minispring.BeanDefinition;
import edu.course.minispring.BeanFactory;
import edu.course.minispring.MiniApplicationContext;
import edu.course.minispring.ProxyFactory;
import edu.course.minispring.ScopeType;
import edu.course.minispring.ScopedBeans;
import edu.course.tests.components.Greeting;
import edu.course.tests.components.nested.ScannedGreeting;

import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

/** Isolates A's container from B's decorator/proxies and C's scope/lifecycle. */
final class ContainerTestComponents implements ScopedBeans {
    final MiniApplicationContext context = new MiniApplicationContext(
            this, ContainerTestComponents::wrapGreeting, RecordingFactory::new, RecordingFactory::getBeanAccessStats);
    private final Map<String, Object> singletons = new HashMap<>();
    int creations;
    int closes;

    @Override
    public Object get(BeanDefinition definition, Supplier<Object> constructTarget, ProxyFactory proxies) {
        if (singletons.containsKey(definition.name())) {
            return singletons.get(definition.name());
        }
        creations++;
        Object target = constructTarget.get();
        if (target instanceof ScannedGreeting greeting) {
            greeting.initialize();
        }
        Object exposed = proxies.wrapIfNeeded(target);
        if (definition.scope() == ScopeType.SINGLETON) {
            singletons.put(definition.name(), exposed);
        }
        return exposed;
    }

    @Override
    public void close() {
        closes++;
        singletons.clear();
    }

    private static Object wrapGreeting(Object target) {
        if (target instanceof ScannedGreeting greeting) {
            return Proxy.newProxyInstance(Greeting.class.getClassLoader(), new Class<?>[]{Greeting.class},
                    (proxy, method, args) -> method.invoke(greeting, args));
        }
        return target;
    }

    private static final class RecordingFactory implements BeanFactory {
        private final BeanFactory delegate;
        private long requests;
        private long successes;

        RecordingFactory(BeanFactory delegate) {
            this.delegate = delegate;
        }

        @Override
        public Object getBean(String name) {
            requests++;
            Object result = delegate.getBean(name);
            successes++;
            return result;
        }

        @Override
        public <T> T getBean(Class<T> type) {
            requests++;
            T result = delegate.getBean(type);
            successes++;
            return result;
        }

        public BeanAccessStats getBeanAccessStats() {
            return new BeanAccessStats(requests, successes, requests - successes);
        }
    }
}
