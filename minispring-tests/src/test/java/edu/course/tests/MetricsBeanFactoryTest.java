package edu.course.tests;

import edu.course.minispring.BeanAccessStats;
import edu.course.minispring.BeanFactory;
import edu.course.minispring.MetricsBeanFactory;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class MetricsBeanFactoryTest {
    @Test
    void t12CountsBothPublicLookupsAndPreservesResultsAndFailure() {
        String bean = "stored bean";
        var failure = new IllegalArgumentException("missing bean");
        BeanFactory delegate = new BeanFactory() {
            @Override
            public Object getBean(String name) {
                if (name.equals("bean")) {
                    return bean;
                }
                throw failure;
            }

            @Override
            public <T> T getBean(Class<T> type) {
                return type.cast(bean);
            }
        };
        var measured = new MetricsBeanFactory(delegate);
        assertEquals(new BeanAccessStats(0, 0, 0), measured.getBeanAccessStats());

        assertSame(bean, measured.getBean("bean"));
        assertSame(bean, measured.getBean(String.class));
        assertSame(failure, assertThrows(IllegalArgumentException.class, () -> measured.getBean("missing")));
        BeanAccessStats snapshot = measured.getBeanAccessStats();
        assertEquals(new BeanAccessStats(3, 2, 1), snapshot);

        assertSame(bean, measured.getBean(String.class));
        assertEquals(new BeanAccessStats(4, 3, 1), measured.getBeanAccessStats());
        assertEquals(new BeanAccessStats(3, 2, 1), snapshot);
    }
}
