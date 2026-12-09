package edu.course.minispring;

import edu.course.minispring.annotation.Qualifier;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Parameter;
import java.util.ArrayDeque;
import java.util.Deque;

final class DefaultBeanFactory implements BeanFactory {
    private final BeanDefinitionRegistry registry;
    private final ScopedBeans scopes;
    private final ProxyFactory proxies;
    private final Runnable requireRunning;
    private final Deque<String> creationPath = new ArrayDeque<>();

    DefaultBeanFactory(BeanDefinitionRegistry registry, ScopedBeans scopes,
                       ProxyFactory proxies, Runnable requireRunning) {
        this.registry = registry;
        this.scopes = scopes;
        this.proxies = proxies;
        this.requireRunning = requireRunning;
    }

    @Override
    public Object getBean(String name) {
        requireRunning.run();
        return resolve(registry.byName(name));
    }

    @Override
    public <T> T getBean(Class<T> type) {
        requireRunning.run();
        return resolveAs(registry.byType(type), type);
    }

    private Object resolve(BeanDefinition definition) {
        String name = definition.name();
        if (creationPath.contains(name)) {
            throw new IllegalStateException("Circular dependency: " + String.join(" -> ", creationPath)
                    + " -> " + name);
        }
        creationPath.addLast(name);
        try {
            return scopes.get(definition, () -> construct(definition), proxies);
        } finally {
            creationPath.removeLast();
        }
    }

    private <T> T resolveAs(BeanDefinition definition, Class<T> type) {
        Object exposedBean = resolve(definition);
        if (!type.isInstance(exposedBean)) {
            throw new IllegalStateException("Bean '" + definition.name() + "' is exposed as "
                    + exposedBean.getClass().getTypeName() + " and cannot be used as " + type.getTypeName());
        }
        return type.cast(exposedBean);
    }

    private Object construct(BeanDefinition definition) {
        Constructor<?>[] constructors = definition.implementation().getConstructors();
        if (constructors.length != 1) {
            throw new IllegalStateException("Bean '" + definition.name()
                    + "' requires exactly one public constructor, found " + constructors.length);
        }
        Constructor<?> constructor = constructors[0];
        Parameter[] parameters = constructor.getParameters();
        Object[] arguments = new Object[parameters.length];
        for (int i = 0; i < parameters.length; i++) {
            arguments[i] = resolveParameter(parameters[i]);
        }
        try {
            if (!constructor.canAccess(null) && !constructor.trySetAccessible()) {
                throw new IllegalAccessException("Public constructor is inaccessible: " + constructor);
            }
            return constructor.newInstance(arguments);
        } catch (InvocationTargetException failure) {
            throw new IllegalStateException("Constructor failed for bean '" + definition.name() + "'",
                    failure.getCause());
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Cannot construct bean '" + definition.name() + "'", failure);
        }
    }

    private Object resolveParameter(Parameter parameter) {
        Class<?> type = parameter.getType();
        Qualifier qualifier = parameter.getAnnotation(Qualifier.class);
        if (qualifier == null) {
            return resolveAs(registry.byType(type), type);
        }
        BeanDefinition selected = registry.byName(qualifier.value());
        if (!type.isAssignableFrom(selected.implementation())) {
            throw new IllegalStateException("Qualified bean '" + selected.name() + "' has type "
                    + selected.implementation().getTypeName() + ", expected " + type.getTypeName());
        }
        return resolveAs(selected, type);
    }
}
