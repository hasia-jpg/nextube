package dev.nextube.jobs;

public class JobNotFoundException extends RuntimeException {

    public JobNotFoundException(String id) {
        super("Job not found");
    }
}
