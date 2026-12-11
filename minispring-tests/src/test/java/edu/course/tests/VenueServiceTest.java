package edu.course.tests;

import edu.course.venue.VenueService;
import edu.course.venue.NoticeSender;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class VenueServiceTest {
    @Test
    void t14RegistersAndSendsTheSameReceiptOnce() {
        var sender = new ObservingNoticeSender();
        var service = sender.service;

        assertEquals(0, service.getRegisteredCount());
        String receipt = service.reserve("A-801", "教学楼 201", "小林");
        assertEquals("场地已登记:A-801:教学楼 201", receipt);
        assertEquals(1, service.getRegisteredCount());
        assertEquals(List.of(new Delivery("小林", receipt, List.of("A-801:教学楼 201"))), sender.deliveries);
    }

    private static final class ObservingNoticeSender implements NoticeSender {
        private final VenueService service = new VenueService(this);
        private final List<Delivery> deliveries = new ArrayList<>();

        @Override
        public void send(String recipient, String message) {
            deliveries.add(new Delivery(recipient, message, service.getRegistrations()));
        }
    }

    private record Delivery(String recipient, String message, List<String> registrationsAtSend) {}
}
