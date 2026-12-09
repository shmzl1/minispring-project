package edu.course.minispring;

import java.util.Objects;
import java.util.function.Supplier;

public final class MetricsBeanFactory implements BeanFactory {
    private final BeanFactory delegate;
    private long successfulRequests;
    private long failedRequests;

    public MetricsBeanFactory(BeanFactory delegate) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
    }

    @Override
    public Object getBean(String name) {
        return measure(() -> delegate.getBean(name));
    }

    @Override
    public <T> T getBean(Class<T> type) {
        return measure(() -> delegate.getBean(type));
    }

    public synchronized BeanAccessStats getBeanAccessStats() {
        return new BeanAccessStats(successfulRequests + failedRequests, successfulRequests, failedRequests);
    }

    private <T> T measure(Supplier<T> lookup) {
        boolean successful = false;
        try {
            T result = lookup.get();
            successful = true;
            return result;
        } finally {
            recordOutcome(successful);
        }
    }

    private synchronized void recordOutcome(boolean successful) {
        if (successful) {
            successfulRequests++;
        } else {
            failedRequests++;
        }
    }
}
