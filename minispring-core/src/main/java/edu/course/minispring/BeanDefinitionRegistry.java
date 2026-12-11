package edu.course.minispring;

import java.lang.reflect.Modifier;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

final class BeanDefinitionRegistry {
    private final Map<String, BeanDefinition> definitions = new LinkedHashMap<>();

    void register(BeanDefinition definition) {
        registerAll(List.of(definition));
    }

    void registerAll(Collection<BeanDefinition> additions) {
        Map<String, BeanDefinition> pending = new LinkedHashMap<>();
        for (BeanDefinition definition : additions) {
            String name = definition.name();
            if (name == null || name.isBlank()) {
                throw new IllegalArgumentException("Bean name must not be blank");
            }
            Class<?> implementation = Objects.requireNonNull(definition.implementation(), "implementation");
            Objects.requireNonNull(definition.scope(), "scope");
            if (implementation.isEnum() || Modifier.isAbstract(implementation.getModifiers())) {
                throw new IllegalArgumentException("Bean '" + name + "' needs a concrete class: "
                        + implementation.getTypeName());
            }
            if (definitions.containsKey(name) || pending.putIfAbsent(name, definition) != null) {
                throw new IllegalArgumentException("Duplicate bean name: " + name);
            }
        }
        definitions.putAll(pending);
    }

    BeanDefinition byName(String name) {
        BeanDefinition definition = definitions.get(name);
        if (definition == null) {
            throw new IllegalStateException("No bean named '" + name + "'");
        }
        return definition;
    }

    BeanDefinition byType(Class<?> type) {
        List<BeanDefinition> candidates = definitions.values().stream()
                .filter(definition -> type.isAssignableFrom(definition.implementation()))
                .toList();
        if (candidates.isEmpty()) {
            throw new IllegalStateException("No bean of type " + type.getTypeName());
        }
        if (candidates.size() > 1) {
            List<String> names = candidates.stream().map(BeanDefinition::name).toList();
            throw new IllegalStateException("Ambiguous beans for " + type.getTypeName() + ": " + names);
        }
        return candidates.getFirst();
    }
}
