package dev.nextube.jobs;

import java.util.concurrent.BlockingQueue;

/**
 * One listener on one job. Take the {@link #snapshot()} first, then read {@link #events()}; nothing that
 * happened in between is lost because the listener was registered before the snapshot was taken.
 */
public final class Subscription implements AutoCloseable {

    private final JobView snapshot;
    private final BlockingQueue<JobEvent> events;
    private final Runnable onClose;
    private volatile boolean closed;

    Subscription(JobView snapshot, BlockingQueue<JobEvent> events, Runnable onClose) {
        this.snapshot = snapshot;
        this.events = events;
        this.onClose = onClose;
    }

    public JobView snapshot() {
        return snapshot;
    }

    public BlockingQueue<JobEvent> events() {
        return events;
    }

    @Override
    public void close() {
        if (!closed) {
            closed = true;
            onClose.run();
        }
    }
}
