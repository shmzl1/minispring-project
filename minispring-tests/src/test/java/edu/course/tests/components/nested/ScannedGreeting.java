package edu.course.tests.components.nested;

import edu.course.minispring.annotation.Component;
import edu.course.minispring.annotation.Init;
import edu.course.minispring.annotation.Monitored;
import edu.course.tests.components.Greeting;
import edu.course.tests.components.TextSource;

@Component
public class ScannedGreeting implements Greeting {
    private final TextSource source;
    private int initializations;

    public ScannedGreeting(TextSource source) {
        this.source = source;
    }

    @Init
    public void initialize() {
        initializations++;
    }

    @Override
    @Monitored
    public String greet() {
        return source.text() + ":" + initializations;
    }
}
