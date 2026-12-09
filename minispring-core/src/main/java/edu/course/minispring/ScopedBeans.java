package edu.course.minispring;

public interface ScopedBeans extends Scope, AutoCloseable {
    @Override
    void close();
}
