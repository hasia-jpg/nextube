package dev.nextube.storage;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Where each job's files live: {@code <root>/<ownerKey>/<jobId>/files/...} and {@code archive.txt}.
 *
 * <p>The owner folder is named by {@link #keyOf(String)}, a one-way hash of the anonymous session id. The
 * session id works like a password, so it must not appear in file paths, backups or the signed download
 * links; the hash cannot be turned back into the id.
 *
 * <p>Everything that turns outside text (a file path from a link) into a path on disk goes through
 * {@link #resolveFile}, which refuses anything outside the job's {@code files} folder.
 */
public final class JobStorage {

    private static final Pattern OWNER_KEY = Pattern.compile("^[0-9a-f]{32}$");
    private static final Pattern JOB_ID = Pattern.compile("^[A-Za-z0-9]{1,32}$");

    private final Path root;

    public JobStorage(Path root) {
        this.root = root.toAbsolutePath().normalize();
    }

    /** The folder name for a session: the first 32 hex characters of its SHA-256. */
    public static String keyOf(String sessionId) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(sessionId.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash).substring(0, 32);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is missing from this Java runtime", e);
        }
    }

    public Path root() {
        return root;
    }

    /** @throws IllegalArgumentException when the key or id is not in the shape this class produces */
    public Path jobDir(String ownerKey, String jobId) {
        if (ownerKey == null || !OWNER_KEY.matcher(ownerKey).matches()) {
            throw new IllegalArgumentException("Invalid owner key");
        }
        if (jobId == null || !JOB_ID.matcher(jobId).matches()) {
            throw new IllegalArgumentException("Invalid job id");
        }
        return root.resolve(ownerKey).resolve(jobId);
    }

    public Path filesDir(String ownerKey, String jobId) {
        return jobDir(ownerKey, jobId).resolve("files");
    }

    public Path archiveFile(String ownerKey, String jobId) {
        return jobDir(ownerKey, jobId).resolve("archive.txt");
    }

    /** Files worth handing to a person: finished, not hidden, not temporary. Sorted by path. */
    public List<StoredFile> listFiles(String ownerKey, String jobId) {
        Path filesDir = filesDir(ownerKey, jobId);
        if (!Files.isDirectory(filesDir, LinkOption.NOFOLLOW_LINKS)) {
            return List.of();
        }
        List<StoredFile> found = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(filesDir)) {
            walk.forEach(path -> {
                try {
                    if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
                        return;
                    }
                    Path relative = filesDir.relativize(path);
                    if (!isDeliverable(relative)) {
                        return;
                    }
                    found.add(new StoredFile(toSlashes(relative), path.getFileName().toString(),
                            Files.size(path), Files.getLastModifiedTime(path).toInstant()));
                } catch (IOException e) {
                    // the file vanished while listing; leave it out
                }
            });
        } catch (IOException e) {
            // a folder vanished mid-walk; return what was found
        }
        found.sort(Comparator.comparing(StoredFile::path));
        return found;
    }

    /**
     * The file on disk for a relative path from a link, or empty. Refuses empty paths, absolute paths,
     * backslashes, NUL, {@code .} and {@code ..} parts, hidden or temporary files, anything that is not a
     * regular file, and anything that - after following links - lies outside the job's files folder.
     */
    public Optional<Path> resolveFile(String ownerKey, String jobId, String relative) {
        if (relative == null || relative.isEmpty() || relative.startsWith("/")
                || relative.indexOf('\\') >= 0 || relative.indexOf('\0') >= 0) {
            return Optional.empty();
        }
        for (String part : relative.split("/", -1)) {
            if (part.isEmpty() || part.equals(".") || part.equals("..")) {
                return Optional.empty();
            }
        }
        Path filesDir = filesDir(ownerKey, jobId);
        Path candidate = filesDir.resolve(relative).normalize();
        if (!candidate.startsWith(filesDir) || !isDeliverable(filesDir.relativize(candidate))) {
            return Optional.empty();
        }
        try {
            Path real = candidate.toRealPath();
            Path realRoot = filesDir.toRealPath();
            if (!real.startsWith(realRoot) || !Files.isRegularFile(real)) {
                return Optional.empty();
            }
            return Optional.of(real);
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    public long jobBytes(String ownerKey, String jobId) {
        return DiskUsage.bytesIn(jobDir(ownerKey, jobId));
    }

    public long ownerBytes(String ownerKey) {
        if (!OWNER_KEY.matcher(ownerKey).matches()) {
            throw new IllegalArgumentException("Invalid owner key");
        }
        return DiskUsage.bytesIn(root.resolve(ownerKey));
    }

    public long totalBytes() {
        return DiskUsage.bytesIn(root);
    }

    /** Removes a job's folder (files and archive). Does nothing when it does not exist. */
    public void deleteJob(String ownerKey, String jobId) {
        Path dir = jobDir(ownerKey, jobId);
        deleteTree(dir);
        Path ownerDir = dir.getParent();
        try (Stream<Path> remaining = Files.list(ownerDir)) {
            if (remaining.findAny().isEmpty()) {
                Files.deleteIfExists(ownerDir); // last job of this owner
            }
        } catch (IOException e) {
            // the owner folder is already gone or still busy
        }
    }

    /** A job folder on disk, whether or not a job still points at it. */
    public record JobDirectory(String ownerKey, String jobId, Instant lastModified) {
    }

    /** Every job folder under the root (for the clean-up of folders no job points at any more). */
    public List<JobDirectory> listJobDirs() {
        List<JobDirectory> dirs = new ArrayList<>();
        if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) {
            return dirs;
        }
        try (Stream<Path> owners = Files.list(root)) {
            owners.filter(p -> OWNER_KEY.matcher(p.getFileName().toString()).matches()
                    && Files.isDirectory(p, LinkOption.NOFOLLOW_LINKS)).forEach(ownerDir -> {
                try (Stream<Path> jobs = Files.list(ownerDir)) {
                    jobs.filter(p -> JOB_ID.matcher(p.getFileName().toString()).matches()
                            && Files.isDirectory(p, LinkOption.NOFOLLOW_LINKS)).forEach(jobDir -> {
                        try {
                            dirs.add(new JobDirectory(ownerDir.getFileName().toString(),
                                    jobDir.getFileName().toString(), newestModification(jobDir)));
                        } catch (IOException e) {
                            // vanished while listing
                        }
                    });
                } catch (IOException e) {
                    // owner folder vanished
                }
            });
        } catch (IOException e) {
            // root vanished
        }
        return dirs;
    }

    // ---- helpers ------------------------------------------------------------------------

    /** Not hidden, not a partial or temporary download. Applies to every part of the path. */
    private static boolean isDeliverable(Path relative) {
        for (Path part : relative) {
            String name = part.toString();
            if (name.startsWith(".")) {
                return false;
            }
        }
        String fileName = relative.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
        return !(fileName.endsWith(".part") || fileName.endsWith(".ytdl") || fileName.endsWith(".tmp")
                || fileName.endsWith(".temp") || fileName.contains(".temp."));
    }

    private static String toSlashes(Path relative) {
        StringBuilder out = new StringBuilder();
        for (Path part : relative) {
            if (out.length() > 0) {
                out.append('/');
            }
            out.append(part);
        }
        return out.toString();
    }

    private static Instant newestModification(Path dir) throws IOException {
        Instant[] newest = {Files.getLastModifiedTime(dir).toInstant()};
        try (Stream<Path> walk = Files.walk(dir)) {
            walk.forEach(p -> {
                try {
                    Instant m = Files.getLastModifiedTime(p, LinkOption.NOFOLLOW_LINKS).toInstant();
                    if (m.isAfter(newest[0])) {
                        newest[0] = m;
                    }
                } catch (IOException e) {
                    // vanished
                }
            });
        }
        return newest[0];
    }

    /** Deletes a folder tree without following symlinks. */
    static void deleteTree(Path dir) {
        if (!Files.exists(dir, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        try {
            Files.walkFileTree(dir, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                    Files.deleteIfExists(file);
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult postVisitDirectory(Path d, IOException e) throws IOException {
                    Files.deleteIfExists(d);
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException e) {
            // best effort: whatever is left is removed by the next sweep
        }
    }
}
