package dev.nextube.jobs;

/** The requested action does not make sense for the job's current state, e.g. pausing a finished job. */
public class InvalidTransitionException extends RuntimeException {

    public InvalidTransitionException(String message) {
        super(message);
    }
}
