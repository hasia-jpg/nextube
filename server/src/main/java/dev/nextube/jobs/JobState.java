package dev.nextube.jobs;

import java.util.Locale;

/** Where a job is in its life. The JSON form is the lower-case name, as the frontend expects. */
public enum JobState {
    QUEUED, RUNNING, PAUSED, COMPLETED, FAILED, CANCELLED;

    public String json() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** Finished for good: completed, failed or cancelled (a failed or cancelled job can still be retried). */
    public boolean isTerminal() {
        return this == COMPLETED || this == FAILED || this == CANCELLED;
    }

    /** Same as {@code fromJson(state).isTerminal()}; false for text that is not a state. */
    public static boolean isTerminal(String json) {
        for (JobState state : values()) {
            if (state.json().equals(json)) {
                return state.isTerminal();
            }
        }
        return false;
    }
}
