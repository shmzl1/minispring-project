package edu.course.minispring;

public interface Context extends BeanFactory, AutoCloseable {
    void register(String name, Class<?> implementation, ScopeType scope);
    void scan(String basePackage);
    void start();
    BeanAccessStats getBeanAccessStats();
    @Override
    void close();
}
