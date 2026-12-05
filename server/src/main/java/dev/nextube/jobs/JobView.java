package dev.nextube.jobs;

import java.util.List;

/**
 * An immutable copy of a job for the API and for SSE snapshots. Field names match the frontend's
 * {@code QueueJob} type (and the Python {@code JobOut}); nulls are sent as null.
 */
public record JobView(
        String id,
        String title,
        String sourceType,
        String sourceUrl,
        String formatLabel,
        double progress,
        String speed,
        String eta,
        String state,
        List<String> logs,
        String failureReason,
        String failureFix,
        String createdAt,
        String finishedAt,
        String thumbnail) {
}
