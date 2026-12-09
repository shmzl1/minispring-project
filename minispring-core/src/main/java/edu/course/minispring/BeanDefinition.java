package edu.course.minispring;

public record BeanDefinition(String name, Class<?> implementation, ScopeType scope) {}
