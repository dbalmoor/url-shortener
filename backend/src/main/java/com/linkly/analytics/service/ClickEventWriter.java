package com.linkly.analytics.service;

import com.linkly.analytics.entity.ClickEvent;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

@Component
public class ClickEventWriter implements SmartLifecycle {

    private static final Logger LOGGER = LoggerFactory.getLogger(ClickEventWriter.class);
    private static final Duration POLL_INTERVAL = Duration.ofSeconds(5);
    private static final int MAX_ATTEMPTS = 3;

    private final ClickEventQueue queue;
    private final ClickEventPersistenceService persistenceService;
    private final Counter failedEvents;
    private final AtomicBoolean running = new AtomicBoolean();

    private volatile Thread worker;

    public ClickEventWriter(
            ClickEventQueue queue,
            ClickEventPersistenceService persistenceService,
            MeterRegistry meterRegistry) {
        this.queue = queue;
        this.persistenceService = persistenceService;
        this.failedEvents = meterRegistry.counter("clicks.persistence.failed");
    }

    @Override
    public void start() {
        if (running.compareAndSet(false, true)) {
            worker = new Thread(this::writeLoop, "linkly-click-writer");
            worker.setDaemon(true);
            worker.start();
        }
    }

    @Override
    public void stop() {
        Thread currentWorker = worker;
        if (running.compareAndSet(true, false) && currentWorker != null) {
            try {
                currentWorker.join(Duration.ofSeconds(30).toMillis());
                if (currentWorker.isAlive()) {
                    LOGGER.warn("Click writer did not drain its queue before shutdown timed out");
                }
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                LOGGER.warn("Interrupted while waiting for the click writer to stop");
            }
        }
    }

    @Override
    public void stop(Runnable callback) {
        stop();
        callback.run();
    }

    @Override
    public boolean isRunning() {
        return running.get();
    }

    @Override
    public boolean isAutoStartup() {
        return true;
    }

    private void writeLoop() {
        while (running.get() || queue.size() > 0) {
            try {
                List<ClickEvent> batch = queue.takeBatch(POLL_INTERVAL);
                if (!batch.isEmpty()) {
                    persistWithRetry(batch);
                }
            } catch (InterruptedException exception) {
                if (running.get()) {
                    Thread.currentThread().interrupt();
                    LOGGER.warn("Click writer interrupted while running");
                    return;
                }
            }
        }
    }

    private void persistWithRetry(List<ClickEvent> batch) {
        RuntimeException lastFailure = null;
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                persistenceService.persistBatch(batch);
                return;
            } catch (RuntimeException exception) {
                lastFailure = exception;
                if (attempt < MAX_ATTEMPTS) {
                    try {
                        Thread.sleep(100L * attempt);
                    } catch (InterruptedException interrupted) {
                        if (!running.get()) {
                            Thread.currentThread().interrupt();
                            break;
                        }
                    }
                }
            }
        }
        failedEvents.increment(batch.size());
        LOGGER.error("Failed to persist a batch of {} click events after retries", batch.size(), lastFailure);
    }
}
