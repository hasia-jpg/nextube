package dev.nextube.code;

import java.nio.file.Path;
import java.util.function.BooleanSupplier;

/** Saves a repository as a ZIP file. {@link GitHubZipFetcher} is the real one; tests use a fake. */
@FunctionalInterface
public interface RepoFetcher {

    /** @param size bytes written, or 0 when it failed; @param problem why it failed, or null on success */
    record Result(long size, String problem) {
        public static Result saved(long size) {
            return new Result(size, null);
        }

        public static Result failed(String problem) {
            return new Result(0, problem);
        }

        public boolean ok() {
            return problem == null;
        }
    }

    /**
     * Saves {@code repoUrl} to {@code target}, writing nothing there unless it succeeds.
     *
     * @throws dev.nextube.core.JobInterruptedException when {@code shouldStop} turns true during the download
     */
    Result fetch(String repoUrl, Path target, long maxBytes, BooleanSupplier shouldStop);
}
