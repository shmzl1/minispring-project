package edu.course.venue;

import edu.course.minispring.Context;
import edu.course.minispring.ScopeType;

public final class VenueDemo {
    private VenueDemo() {}

    public static void registerBeans(Context context) {
        context.register("emailNotice", EmailNoticeSender.class, ScopeType.SINGLETON);
        context.register("venueService", VenueService.class, ScopeType.SINGLETON);
    }
}
