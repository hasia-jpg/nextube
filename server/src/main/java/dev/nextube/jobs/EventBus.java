package dev.nextube.jobs;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.LinkedBlockingDeque;

/** Fan-out of job events to listeners. Publishing never blocks: a full queue drops its oldest event. */
final class EventBus {

    static final int QUEUE_CAPACITY = 1000;

    private final Map<String, Set<LinkedBlockingDeque<JobEvent>>> listeners = new ConcurrentHashMap<>();

    LinkedBlockingDeque<JobEvent> subscribe(String jobId) {
        LinkedBlockingDeque<JobEvent> queue = new LinkedBlockingDeque<>(QUEUE_CAPACITY);
        listeners.computeIfAbsent(jobId, id -> new CopyOnWriteArraySet<>()).add(queue);
        return queue;
    }

    void unsubscribe(String jobId, LinkedBlockingDeque<JobEvent> queue) {
        listeners.computeIfPresent(jobId, (id, set) -> {
            set.remove(queue);
            return set.isEmpty() ? null : set;
        });
    }

    void publish(JobEvent event) {
        Set<LinkedBlockingDeque<JobEvent>> set = listeners.get(event.jobId());
        if (set == null) {
            return;
        }
        for (LinkedBlockingDeque<JobEvent> queue : set) {
            while (!queue.offerLast(event)) {
                queue.pollFirst(); // drop the oldest rather than block the worker
            }
        }
    }
}
