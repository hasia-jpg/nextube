package dev.nextube.download;

/** What a running download reports to, and asks of, the job around it. */
public interface DownloadContext {

    void log(String message);

    /** Overall progress of the job, 0 to 99.9, with speed and ETA already formatted for display. */
    void progress(double percent, String speed, String eta);

    /** True once the person paused or cancelled the job. */
    boolean shouldStop();
}
