package edu.course.tests.components;

import edu.course.minispring.annotation.Component;

// A directly annotated interface must still be excluded by the scanner.
@Component
public interface Greeting {
    String greet();
}
