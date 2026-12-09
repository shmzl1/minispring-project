package edu.course.minispring;

import edu.course.minispring.annotation.Destroy;
import edu.course.minispring.annotation.Init;

import java.lang.annotation.Annotation;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Objects;
import java.util.function.Supplier;

public final class DefaultScopedBeans implements ScopedBeans {
    private final SingletonScope singletonScope = new SingletonScope();
    private final Scope prototypeScope = new PrototypeScope();
    private boolean closed;

    @Override
    public Object get(BeanDefinition definition, Supplier<Object> constructTarget, ProxyFactory proxies) {
        if (closed) {
            throw new IllegalStateException("Bean scopes are closed");
        }
        Scope scope = switch (definition.scope()) {
            case SINGLETON -> singletonScope;
            case PROTOTYPE -> prototypeScope;
        };
        return scope.get(definition, constructTarget, proxies);
    }

    @Override
    public void close() {
        if (!closed) {
            closed = true;
            singletonScope.destroyAll();
        }
    }

    private static ManagedBean create(
            BeanDefinition definition, Supplier<Object> constructTarget, ProxyFactory proxies) {
        Object target = Objects.requireNonNull(constructTarget.get(), "Bean target");
        invokeCallback(definition.name(), target, Init.class);
        Object exposed = Objects.requireNonNull(proxies.wrapIfNeeded(target), "Exposed bean");
        return new ManagedBean(target, exposed);
    }

    private static void invokeCallback(String beanName, Object target, Class<? extends Annotation> annotation) {
        var callbacks = Arrays.stream(target.getClass().getMethods())
                .filter(method -> !method.isBridge() && method.isAnnotationPresent(annotation))
                .toList();
        if (callbacks.isEmpty()) {
            return;
        }
        String description = "@" + annotation.getSimpleName() + " callback for bean '" + beanName + "'";
        if (callbacks.size() > 1) {
            throw new IllegalStateException("Multiple " + description + " methods");
        }
        Method callback = callbacks.getFirst();
        if (Modifier.isStatic(callback.getModifiers())
                || callback.getParameterCount() != 0 || callback.getReturnType() != void.class) {
            throw new IllegalStateException(description + " must be a public no-argument void instance method");
        }
        try {
            if (!callback.canAccess(target) && !callback.trySetAccessible()) {
                throw new IllegalStateException(description + " is inaccessible");
            }
            callback.invoke(target);
        } catch (InvocationTargetException failure) {
            throw new IllegalStateException(description + " failed", failure.getCause());
        } catch (IllegalAccessException failure) {
            throw new IllegalStateException(description + " is inaccessible", failure);
        }
    }

    private record ManagedBean(Object target, Object exposed) {}

    private static final class SingletonScope implements Scope {
        private final LinkedHashMap<String, ManagedBean> instances = new LinkedHashMap<>();

        @Override
        public Object get(BeanDefinition definition, Supplier<Object> constructTarget, ProxyFactory proxies) {
            ManagedBean existing = instances.get(definition.name());
            if (existing != null) {
                return existing.exposed();
            }
            ManagedBean created = create(definition, constructTarget, proxies);
            instances.put(definition.name(), created);
            return created.exposed();
        }

        private void destroyAll() {
            IllegalStateException failures = null;
            try {
                for (var entry : instances.reversed().entrySet()) {
                    try {
                        invokeCallback(entry.getKey(), entry.getValue().target(), Destroy.class);
                    } catch (RuntimeException failure) {
                        if (failures == null) {
                            failures = new IllegalStateException("Failed to destroy singleton beans", failure);
                        } else {
                            failures.addSuppressed(failure);
                        }
                    }
                }
            } finally {
                instances.clear();
            }
            if (failures != null) {
                throw failures;
            }
        }
    }

    private static final class PrototypeScope implements Scope {
        @Override
        public Object get(BeanDefinition definition, Supplier<Object> constructTarget, ProxyFactory proxies) {
            return create(definition, constructTarget, proxies).exposed();
        }
    }
}
