package com.linkly.analytics.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.linkly.analytics.entity.ClickEvent;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Instant;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

class ClickEventQueueTest {

    @Test
    void dropsEventsWithoutBlockingWhenCapacityIsReachedAndCountsDrops() {
        SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();
        ClickEventQueue queue = new ClickEventQueue(meterRegistry);
        ClickEvent event = new ClickEvent(1, Instant.now(), "a".repeat(64), null, null);

        for (int index = 0; index < ClickEventQueue.CAPACITY; index++) {
            assertTrue(queue.offer(event));
        }

        assertFalse(queue.offer(event));
        assertEquals(ClickEventQueue.CAPACITY, queue.size());
        assertEquals(1.0, meterRegistry.counter("clicks.dropped").count());
    }

    @Test
    void drainsAtMostFiveHundredEventsPerBatch() throws InterruptedException {
        ClickEventQueue queue = new ClickEventQueue(new SimpleMeterRegistry());
        ClickEvent event = new ClickEvent(1, Instant.now(), "a".repeat(64), null, null);
        for (int index = 0; index <= ClickEventQueue.MAX_BATCH_SIZE; index++) {
            queue.offer(event);
        }

        List<ClickEvent> firstBatch = queue.takeBatch(Duration.ZERO);
        List<ClickEvent> secondBatch = queue.takeBatch(Duration.ZERO);

        assertEquals(ClickEventQueue.MAX_BATCH_SIZE, firstBatch.size());
        assertEquals(1, secondBatch.size());
        assertEquals(0, queue.size());
    }
}
