package edu.course.minispring;

public interface ProxyFactory {
    Object wrapIfNeeded(Object initializedTarget);
}
