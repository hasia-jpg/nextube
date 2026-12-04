package dev.nextube.process;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Runs an external program (yt-dlp, ffmpeg) without a shell and captures its output.
 *
 * <p>Arguments are passed as a list, so nothing is interpreted by a shell. Both output streams are
 * read concurrently so a chatty process cannot block on a full pipe.
 */
public final class ProcessRunner {

    private static final long JOIN_MILLIS = 5_000;

    private ProcessRunner() {
    }

    public record Result(int exitCode, String stdout, String stderr) {
    }

    public static Result run(List<String> command, Duration timeout)
            throws IOException, InterruptedException, TimeoutException {
        Process process = new ProcessBuilder(command).start();
        process.getOutputStream().close();

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        Thread outThread = Thread.ofVirtual().start(() -> drain(process.getInputStream(), out));
        Thread errThread = Thread.ofVirtual().start(() -> drain(process.getErrorStream(), err));

        boolean finished;
        try {
            finished = process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            process.destroyForcibly();
            throw e;
        }
        if (!finished) {
            process.destroyForcibly();
            outThread.join(JOIN_MILLIS);
            errThread.join(JOIN_MILLIS);
            throw new TimeoutException("Process timed out after " + timeout);
        }
        outThread.join(JOIN_MILLIS);
        errThread.join(JOIN_MILLIS);
        return new Result(process.exitValue(),
                out.toString(StandardCharsets.UTF_8), err.toString(StandardCharsets.UTF_8));
    }

    private static void drain(InputStream in, ByteArrayOutputStream sink) {
        try (in) {
            in.transferTo(sink);
        } catch (IOException ignored) {
            // the process closed the stream or was killed
        }
    }
}
