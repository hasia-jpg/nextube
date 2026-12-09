package dev.nextube.storage;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Holds each visitor's cookies.txt for a short time: one file per session at {@code <root>/<ownerKey>.txt},
 * outside the job folders so the job clean-up and the disk count never touch it.
 *
 * <p>A cookie file is a credential, so: the file name is the hash of the session id (never the id), the
 * file is readable only by the server's user where the system allows it, nothing about its content is
 * ever logged, and it expires {@code ttl} after it was saved. A job gets its own <em>copy</em> for the
 * length of the run, because yt-dlp writes back to the file it is given.
 */
public final class CookieStore implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(CookieStore.class);

    /** What the person may see about their file. */
    public record Status(int count, Instant savedAt, Instant expiresAt) {
    }

    private final Path root;
    private final Duration ttl;
    private final Clock clock;
    private ScheduledExecutorService scheduler;

    public CookieStore(Path root, Duration ttl, Clock clock) {
        this.root = root.toAbsolutePath().normalize();
        this.ttl = ttl;
        this.clock = clock;
    }

    /** Stores already-cleaned cookie text, replacing any earlier file for this session. */
    public Status save(String sessionId, String cleanedText, int count) {
        Path target = fileFor(sessionId);
        Path temp = null;
        try {
            Files.createDirectories(root);
            restrict(root, "rwx------");
            temp = Files.createTempFile(root, "upload-", ".tmp");
            restrict(temp, "rw-------");
            Files.writeString(temp, cleanedText, StandardCharsets.UTF_8);
            try {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (java.nio.file.AtomicMoveNotSupportedException e) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
            temp = null;
            Instant now = clock.instant();
            Files.setLastModifiedTime(target, java.nio.file.attribute.FileTime.from(now));
            return new Status(count, now, now.plus(ttl));
        } catch (IOException e) {
            throw new UncheckedIOException("Could not store the cookies file", e);
        } finally {
            if (temp != null) {
                try {
                    Files.deleteIfExists(temp);
                } catch (IOException ignored) {
                    // the sweep removes stray temp files
                }
            }
        }
    }

    /** The session's file, if there is one that has not expired. An expired one is deleted here. */
    public Optional<Status> status(String sessionId) {
        Path file = fileFor(sessionId);
        Instant saved = savedAt(file);
        if (saved == null) {
            return Optional.empty();
        }
        Instant expires = saved.plus(ttl);
        if (!clock.instant().isBefore(expires)) {
            deleteQuietly(file);
            return Optional.empty();
        }
        try {
            long count = Files.readAllLines(file, StandardCharsets.UTF_8).stream()
                    .filter(l -> !l.isBlank() && (!l.startsWith("#") || l.startsWith("#HttpOnly_")))
                    .count();
            return Optional.of(new Status((int) count, saved, expires));
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    /** Removes the session's file. True when there was one. */
    public boolean delete(String sessionId) {
        try {
            return Files.deleteIfExists(fileFor(sessionId));
        } catch (IOException e) {
            throw new UncheckedIOException("Could not delete the cookies file", e);
        }
    }

    /**
     * Copies the session's cookies to {@code target} for one run of a job. Returns false when the session
     * has none (or they expired), so the job simply runs without them.
     */
    public boolean copyTo(String sessionId, Path target) {
        if (status(sessionId).isEmpty()) {
            return false;
        }
        try {
            Files.createDirectories(target.getParent());
            Files.copy(fileFor(sessionId), target, StandardCopyOption.REPLACE_EXISTING);
            restrict(target, "rw-------");
            return true;
        } catch (java.nio.file.NoSuchFileException e) {
            return false; // deleted while the job was starting
        } catch (IOException e) {
            throw new UncheckedIOException("Could not prepare the cookies file for the job", e);
        }
    }

    /** Deletes expired files and stray temp files. Returns how many were removed. */
    public int sweep() {
        if (!Files.isDirectory(root)) {
            return 0;
        }
        int removed = 0;
        Instant now = clock.instant();
        try (DirectoryStream<Path> files = Files.newDirectoryStream(root)) {
            for (Path file : files) {
                String name = file.getFileName().toString();
                Instant saved = savedAt(file);
                boolean expired = saved != null && !now.isBefore(saved.plus(ttl));
                boolean strayTemp = name.endsWith(".tmp") && saved != null
                        && now.isAfter(saved.plus(Duration.ofMinutes(10)));
                if ((expired && name.endsWith(".txt")) || strayTemp) {
                    deleteQuietly(file);
                    removed++;
                }
            }
        } catch (IOException e) {
            log.warn("Cookie clean-up could not list its folder: {}", e.getClass().getSimpleName());
        }
        return removed;
    }

    /** Starts the timer that removes expired files. */
    public synchronized void start() {
        if (scheduler != null) {
            return;
        }
        scheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "nextube-cookie-sweep");
            thread.setDaemon(true);
            return thread;
        });
        scheduler.scheduleWithFixedDelay(() -> {
            try {
                sweep();
            } catch (RuntimeException e) {
                log.warn("Cookie clean-up failed: {}", e.getClass().getSimpleName());
            }
        }, 1, 10, TimeUnit.MINUTES);
    }

    @Override
    public synchronized void close() {
        if (scheduler != null) {
            scheduler.shutdownNow();
            scheduler = null;
        }
    }

    private Path fileFor(String sessionId) {
        return root.resolve(JobStorage.keyOf(sessionId) + ".txt");
    }

    private static Instant savedAt(Path file) {
        try {
            if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
                return null;
            }
            return Files.getLastModifiedTime(file, LinkOption.NOFOLLOW_LINKS).toInstant();
        } catch (IOException e) {
            return null;
        }
    }

    private static void deleteQuietly(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            log.warn("Could not delete an expired cookies file");
        }
    }

    /** Owner-only permissions where the file system has them (not on Windows). */
    private static void restrict(Path path, String permissions) {
        try {
            Files.setPosixFilePermissions(path, PosixFilePermissions.fromString(permissions));
        } catch (UnsupportedOperationException | IOException ignored) {
            // no POSIX permissions here; the folder is still outside anything that is served
        }
    }
}
