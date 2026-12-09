package edu.course.tests.discovery;

import edu.course.minispring.annotation.Component;

public final class DiscoveryProbe {
    public static boolean initialized;

    @Component
    public static class URLStore {
        static {
            initialized = true;
        }
    }
}
