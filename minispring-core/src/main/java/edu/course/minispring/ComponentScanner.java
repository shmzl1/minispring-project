package edu.course.minispring;

import edu.course.minispring.annotation.Component;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Modifier;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.TreeSet;
import javax.lang.model.SourceVersion;

final class ComponentScanner {
    private ComponentScanner() {}

    static List<BeanDefinition> scan(String basePackage) {
        if (basePackage == null || !SourceVersion.isName(basePackage, SourceVersion.RELEASE_21)) {
            throw new IllegalArgumentException("Invalid package name: " + basePackage);
        }
        ClassLoader loader = Thread.currentThread().getContextClassLoader();
        if (loader == null) {
            loader = ComponentScanner.class.getClassLoader();
        }
        var classNames = new TreeSet<String>();
        try {
            Enumeration<URL> roots = loader.getResources(basePackage.replace('.', '/'));
            while (roots.hasMoreElements()) {
                URL root = roots.nextElement();
                if (!root.getProtocol().equals("file")) {
                    continue;
                }
                Path directory = Path.of(root.toURI());
                if (Files.isDirectory(directory)) {
                    try (var files = Files.walk(directory)) {
                        files.filter(Files::isRegularFile)
                                .map(directory::relativize)
                                .map(Path::toString)
                                .filter(name -> name.endsWith(".class"))
                                .map(name -> name.substring(0, name.length() - ".class".length()))
                                .map(name -> basePackage + "." + name.replace(File.separatorChar, '.'))
                                .forEach(classNames::add);
                    }
                }
            }
        } catch (IOException | UncheckedIOException | URISyntaxException e) {
            throw new IllegalStateException("Cannot scan class directories for " + basePackage, e);
        }

        var definitions = new ArrayList<BeanDefinition>();
        for (String name : classNames) {
            try {
                Class<?> type = Class.forName(name, false, loader);
                if (isComponent(type)) {
                    String simpleName = type.getSimpleName();
                    int first = simpleName.codePointAt(0);
                    String beanName = Character.toString(Character.toLowerCase(first))
                            + simpleName.substring(Character.charCount(first));
                    definitions.add(new BeanDefinition(beanName, type, ScopeType.SINGLETON));
                }
            } catch (ClassNotFoundException | LinkageError e) {
                throw new IllegalStateException("Cannot inspect component class " + name, e);
            }
        }
        return definitions;
    }

    private static boolean isComponent(Class<?> type) {
        return type.getDeclaredAnnotation(Component.class) != null
                && !Modifier.isAbstract(type.getModifiers())
                && !type.isEnum()
                && !type.isAnonymousClass()
                && !type.isLocalClass()
                && (!type.isMemberClass() || Modifier.isStatic(type.getModifiers()))
                && type.getConstructors().length > 0;
    }
}
