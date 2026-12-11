package edu.course.minispring;

import java.util.Objects;
import java.util.function.Function;
import java.util.function.Supplier;

public final class MiniApplicationContext implements Context {
    private enum State { NEW, RUNNING, CLOSED }

    private final BeanDefinitionRegistry definitions = new BeanDefinitionRegistry();
    private final ScopedBeans scopes;
    private final BeanFactory external;
    private final Supplier<BeanAccessStats> accessStats;
    private State state = State.NEW;

    public MiniApplicationContext() {
        this(new DefaultScopedBeans(), new JdkProxyFactory(),
                MetricsBeanFactory::new, MetricsBeanFactory::getBeanAccessStats);
    }

    /** Both lookup and the snapshot use the same decorator instance. */
    public <M extends BeanFactory> MiniApplicationContext(
            ScopedBeans scopes, ProxyFactory proxies,
            Function<BeanFactory, M> decorate, Function<M, BeanAccessStats> snapshot) {
        this.scopes = Objects.requireNonNull(scopes, "scopes");
        var factory = new DefaultBeanFactory(definitions, scopes, Objects.requireNonNull(proxies, "proxies"),
                () -> requireState(State.RUNNING, "getBean"));
        M measured = Objects.requireNonNull(decorate.apply(factory), "metrics decorator");
        this.external = measured;
        this.accessStats = () -> snapshot.apply(measured);
    }

    @Override
    public void register(String name, Class<?> implementation, ScopeType scope) {
        requireState(State.NEW, "register");
        definitions.register(new BeanDefinition(name, implementation, scope));
    }

    @Override
    public void scan(String basePackage) {
        requireState(State.NEW, "scan");
        definitions.registerAll(ComponentScanner.scan(basePackage));
    }

    @Override
    public void start() {
        requireState(State.NEW, "start");
        state = State.RUNNING;
    }

    @Override
    public Object getBean(String name) {
        return external.getBean(name);
    }

    @Override
    public <T> T getBean(Class<T> type) {
        return external.getBean(type);
    }

    @Override
    public BeanAccessStats getBeanAccessStats() {
        return accessStats.get();
    }

    @Override
    public void close() {
        if (state != State.CLOSED) {
            state = State.CLOSED;
            scopes.close();
        }
    }

    private void requireState(State required, String operation) {
        if (state != required) {
            throw new IllegalStateException(operation + " requires " + required + " (current state: " + state + ")");
        }
    }
}
