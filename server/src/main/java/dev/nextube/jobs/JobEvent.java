package dev.nextube.jobs;

/**
 * A live change to a job, sent over SSE. {@link #type()} is also the SSE event name and is part of the
 * JSON data, as in the Python version.
 */
public sealed interface JobEvent {

    String type();

    String jobId();

    record StateEvent(String type, String jobId, String state, double progress) implements JobEvent {
    }

    record ProgressEvent(String type, String jobId, double progress, String speed, String eta)
            implements JobEvent {
    }

    record LogEvent(String type, String jobId, String line) implements JobEvent {
    }

    static StateEvent state(String jobId, String state, double progress) {
        return new StateEvent("state", jobId, state, progress);
    }

    static ProgressEvent progress(String jobId, double progress, String speed, String eta) {
        return new ProgressEvent("progress", jobId, progress, speed, eta);
    }

    static LogEvent log(String jobId, String line) {
        return new LogEvent("log", jobId, line);
    }
}
