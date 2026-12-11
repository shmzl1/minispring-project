package edu.course.venue;

import edu.course.minispring.annotation.Monitored;
import edu.course.minispring.annotation.Qualifier;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public final class VenueService implements VenueOperations {
    private final NoticeSender notices;
    private final List<String> registrations = new ArrayList<>();

    public VenueService(@Qualifier("emailNotice") NoticeSender notices) {
        this.notices = Objects.requireNonNull(notices, "notices");
    }

    @Override
    @Monitored
    public String reserve(String activityId, String room, String leader) {
        Objects.requireNonNull(activityId, "activityId");
        Objects.requireNonNull(room, "room");
        Objects.requireNonNull(leader, "leader");
        String registration = activityId + ":" + room;
        registrations.add(registration);
        String receipt = "场地已登记:" + registration;
        notices.send(leader, receipt);
        return receipt;
    }

    @Override
    public int getRegisteredCount() {
        return registrations.size();
    }

    public List<String> getRegistrations() {
        return List.copyOf(registrations);
    }
}
