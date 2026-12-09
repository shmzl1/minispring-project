package edu.course.minispring;

import java.util.function.Supplier;

public interface Scope {
    Object get(BeanDefinition definition, Supplier<Object> constructTarget, ProxyFactory proxies);
}
