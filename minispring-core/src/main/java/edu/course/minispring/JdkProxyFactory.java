package edu.course.minispring;

import edu.course.minispring.annotation.Monitored;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.logging.Logger;
import java.util.stream.Collectors;

public final class JdkProxyFactory implements ProxyFactory {
    private final Logger logger;
    private final List<MethodInvocation.Interceptor> interceptors = List.of(this::log, this::time);

    public JdkProxyFactory() {
        this(Logger.getLogger(JdkProxyFactory.class.getName()));
    }

    public JdkProxyFactory(Logger logger) {
        this.logger = Objects.requireNonNull(logger, "logger");
    }

    @Override
    public Object wrapIfNeeded(Object initializedTarget) {
        Objects.requireNonNull(initializedTarget, "initializedTarget");
        Class<?> targetType = initializedTarget.getClass();
        var monitored = Arrays.stream(targetType.getMethods())
                .filter(method -> !Modifier.isStatic(method.getModifiers()))
                .filter(method -> !method.getDeclaringClass().isInterface())
                .filter(method -> method.isAnnotationPresent(Monitored.class))
                .map(Signature::of)
                .collect(Collectors.toUnmodifiableSet());
        if (monitored.isEmpty()) {
            return initializedTarget;
        }

        var interfaces = new LinkedHashSet<Class<?>>();
        for (Class<?> type = targetType; type != null; type = type.getSuperclass()) {
            interfaces.addAll(Arrays.asList(type.getInterfaces()));
        }
        if (interfaces.isEmpty()) {
            throw new IllegalStateException("@Monitored bean must implement an interface: " + targetType.getName());
        }
        boolean hasMonitoredInterfaceMethod = interfaces.stream()
                .flatMap(type -> Arrays.stream(type.getMethods()))
                .filter(method -> !Modifier.isStatic(method.getModifiers()))
                .anyMatch(method -> monitored.contains(Signature.of(method)));
        if (!hasMonitoredInterfaceMethod) {
            return initializedTarget;
        }

        return Proxy.newProxyInstance(targetType.getClassLoader(), interfaces.toArray(Class<?>[]::new),
                (proxy, method, arguments) -> {
                    if (method.getDeclaringClass() == Object.class) {
                        return switch (method.getName()) {
                            case "equals" -> proxy == arguments[0];
                            case "hashCode" -> System.identityHashCode(proxy);
                            default -> initializedTarget.toString();
                        };
                    }
                    if (monitored.contains(Signature.of(method))) {
                        return new MethodInvocation(initializedTarget, method, arguments, interceptors).proceed();
                    }
                    return MethodInvocation.invokeTarget(initializedTarget, method, arguments);
                });
    }

    private Object log(MethodInvocation invocation) throws Throwable {
        logger.info(() -> "log-enter " + invocation.methodName());
        try {
            return invocation.proceed();
        } finally {
            logger.info(() -> "log-exit " + invocation.methodName());
        }
    }

    private Object time(MethodInvocation invocation) throws Throwable {
        logger.info(() -> "timer-start " + invocation.methodName());
        long start = System.nanoTime();
        try {
            return invocation.proceed();
        } finally {
            long elapsed = System.nanoTime() - start;
            logger.info(() -> "timer-end " + invocation.methodName() + " " + elapsed + " ns");
        }
    }

    private record Signature(String methodName, List<Class<?>> parameterTypes) {
        private static Signature of(Method method) {
            return new Signature(method.getName(), List.of(method.getParameterTypes()));
        }
    }
}
