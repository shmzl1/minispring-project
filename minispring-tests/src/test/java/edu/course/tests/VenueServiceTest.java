package edu.course.tests;

import edu.course.venue.VenueService;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class VenueServiceTest {
    @Test
    void t14RegistersAndSendsTheSameReceiptOnce() {
        List<Delivery> deliveries = new ArrayList<>();
        var service = new VenueService((recipient, message) -> deliveries.add(new Delivery(recipient, message)));

        assertEquals(0, service.getRegisteredCount());
        String receipt = service.reserve("A-801", "教学楼 201", "小林");
        assertEquals("场地已登记:A-801:教学楼 201", receipt);
        assertEquals(1, service.getRegisteredCount());
        assertEquals(List.of(new Delivery("小林", receipt)), deliveries);
    }

    private record Delivery(String recipient, String message) {}
}
