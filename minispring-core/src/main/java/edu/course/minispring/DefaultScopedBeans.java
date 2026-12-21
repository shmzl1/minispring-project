package edu.course.minispring;

import edu.course.minispring.annotation.Destroy;
import edu.course.minispring.annotation.Init;

import java.lang.annotation.Annotation;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.LinkedHashMap;
import java.util.Objects;
import java.util.function.Supplier;

public final class DefaultScopedBeans implements ScopedBeans {
    private final SingletonScope singletonScope = new SingletonScope();
    private final Scope prototypeScope = new PrototypeScope();
    private boolean closed;

    @Override
    public Object get(BeanDefinition definition, Supplier<Object> constructTarget, ProxyFactory proxies) {
        requireOpen();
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

    private void requireOpen() {
        if (closed) {
            throw new IllegalStateException("Bean scopes are closed");
        }
    }

    private ManagedBean create(
            BeanDefinition definition, Supplier<Object> constructTarget, ProxyFactory proxies) {
        Object target = Objects.requireNonNull(constructTarget.get(), "Bean target");
        requireOpen();
        LifecycleCallback initializer = findCallback(definition.name(), target.getClass(), Init.class);
        LifecycleCallback destroyer = definition.scope() == ScopeType.SINGLETON
                ? findCallback(definition.name(), target.getClass(), Destroy.class) : null;
        invokeCallback(initializer, target);
        try {
            requireOpen();
            Object exposed = Objects.requireNonNull(proxies.wrapIfNeeded(target), "Exposed bean");
            requireOpen();
            return new ManagedBean(target, exposed, destroyer);
        } catch (RuntimeException | Error failure) {
            try {
                invokeCallback(destroyer, target);
            } catch (RuntimeException | Error cleanupFailure) {
                if (cleanupFailure != failure) {
                    failure.addSuppressed(cleanupFailure);
                }
            }
            throw failure;
        }
    }

    private static LifecycleCallback findCallback(
            String beanName, Class<?> targetType, Class<? extends Annotation> annotation) {
        String description = "@" + annotation.getSimpleName() + " callback for bean '" + beanName + "'";
        for (Class<?> type = targetType; type != null; type = type.getSuperclass()) {
            for (Method method : type.getDeclaredMethods()) {
                if (!Modifier.isPublic(method.getModifiers()) && method.isAnnotationPresent(annotation)) {
                    throw new IllegalStateException(description + " must be public: " + method);
                }
            }
        }
        Method callback = null;
        for (Method method : targetType.getMethods()) {
            if (!method.isAnnotationPresent(annotation)) {
                continue;
            }
            if (Modifier.isStatic(method.getModifiers())
                    || method.getParameterCount() != 0 || method.getReturnType() != void.class) {
                throw new IllegalStateException(description + " must be a public no-argument void instance method");
            }
            // A visibility bridge may be the only public view of an inherited callback.
            // After validating void(), equal names identify the same virtual method.
            if (callback != null && !callback.getName().equals(method.getName())) {
                throw new IllegalStateException("Multiple " + description + " methods");
            }
            callback = method;
        }
        return callback == null ? null : new LifecycleCallback(callback, description);
    }

    private static void invokeCallback(LifecycleCallback callback, Object target) {
        if (callback == null) {
            return;
        }
        Method method = callback.method();
        String description = callback.description();
        try {
            if (!method.canAccess(target) && !method.trySetAccessible()) {
                throw new IllegalStateException(description + " is inaccessible");
            }
            method.invoke(target);
        } catch (InvocationTargetException failure) {
            throw new IllegalStateException(description + " failed", failure.getCause());
        } catch (IllegalAccessException failure) {
            throw new IllegalStateException(description + " is inaccessible", failure);
        }
    }

    private record LifecycleCallback(Method method, String description) {}

    private record ManagedBean(Object target, Object exposed, LifecycleCallback destroyer) {}

    private final class SingletonScope implements Scope {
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
                for (ManagedBean bean : instances.reversed().values()) {
                    try {
                        invokeCallback(bean.destroyer(), bean.target());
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

    private final class PrototypeScope implements Scope {
        @Override
        public Object get(BeanDefinition definition, Supplier<Object> constructTarget, ProxyFactory proxies) {
            return create(definition, constructTarget, proxies).exposed();
        }
    }
}
