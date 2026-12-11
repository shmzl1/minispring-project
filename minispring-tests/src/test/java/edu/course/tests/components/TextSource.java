package edu.course.tests.components;

import edu.course.minispring.annotation.Component;

@Component
public class TextSource {
    public String text() {
        return "hello";
    }

    public static class UnmarkedSource extends TextSource {}

    @Component
    public abstract static class AbstractSource extends TextSource {}
}
