package edu.course.minispring;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.List;

final class MethodInvocation {
    @FunctionalInterface
    interface Interceptor {
        Object invoke(MethodInvocation invocation) throws Throwable;
    }

    private final Object target;
    private final Method method;
    private final Object[] arguments;
    private final List<Interceptor> interceptors;
    private int nextInterceptor;

    MethodInvocation(Object target, Method method, Object[] arguments, List<Interceptor> interceptors) {
        this.target = target;
        this.method = method;
        this.arguments = arguments;
        this.interceptors = interceptors;
    }

    String methodName() {
        return target.getClass().getSimpleName() + "." + method.getName();
    }

    Object proceed() throws Throwable {
        if (nextInterceptor < interceptors.size()) {
            return interceptors.get(nextInterceptor++).invoke(this);
        }
        return invokeTarget(target, method, arguments);
    }

    static Object invokeTarget(Object target, Method method, Object[] arguments) throws Throwable {
        try {
            if (!method.canAccess(target) && !method.trySetAccessible()) {
                throw new IllegalAccessException(method.toString());
            }
            return method.invoke(target, arguments);
        } catch (InvocationTargetException failure) {
            throw failure.getCause();
        } catch (IllegalAccessException failure) {
            throw new IllegalStateException("Cannot invoke " + method, failure);
        }
    }
}
