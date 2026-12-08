package dev.nextube.storage;

import java.time.Instant;

/**
 * A finished file inside a job's folder.
 *
 * @param path relative to the job's {@code files} folder, with {@code /} between parts
 * @param name the last part of {@code path}
 */
public record StoredFile(String path, String name, long size, Instant modifiedAt) {
}
