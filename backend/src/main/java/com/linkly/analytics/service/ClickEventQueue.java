package com.linkly.analytics.service;

import com.linkly.analytics.entity.ClickEvent;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.springframework.stereotype.Component;

@Component
public class ClickEventQueue {

    static final int CAPACITY = 10_000;
    static final int MAX_BATCH_SIZE = 500;

    private final ArrayBlockingQueue<ClickEvent> queue = new ArrayBlockingQueue<>(CAPACITY);
    private final Counter dropped;

    public ClickEventQueue(MeterRegistry meterRegistry) {
        this.dropped = meterRegistry.counter("clicks.dropped");
    }

    public boolean offer(ClickEvent event) {
        if (queue.offer(event)) {
            return true;
        }
        dropped.increment();
        return false;
    }

    List<ClickEvent> takeBatch(Duration wait) throws InterruptedException {
        ClickEvent first = queue.poll(wait.toMillis(), TimeUnit.MILLISECONDS);
        if (first == null) {
            return List.of();
        }
        List<ClickEvent> batch = new ArrayList<>(MAX_BATCH_SIZE);
        batch.add(first);
        queue.drainTo(batch, MAX_BATCH_SIZE - 1);
        return batch;
    }

    int size() {
        return queue.size();
    }
}
