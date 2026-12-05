package dev.nextube.core;

/** A download stopped because the person paused or cancelled the job. Not a failure. */
public class JobInterruptedException extends RuntimeException {

    public JobInterruptedException() {
        super("Interrupted by user");
    }
}
