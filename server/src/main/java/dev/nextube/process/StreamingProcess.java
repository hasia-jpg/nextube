package dev.nextube.process;

import dev.nextube.core.JobInterruptedException;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * Real {@link CommandExecutor}: no shell, both streams merged and read as UTF-8, and a watcher that
 * kills the whole process tree (yt-dlp starts ffmpeg, and on Windows yt-dlp.exe starts a child) as soon
 * as {@code shouldStop} turns true.
 */
public final class StreamingProcess implements CommandExecutor {

    private static final long POLL_MILLIS = 200;

    @Override
    public int run(List<String> command, Consumer<String> onLine, BooleanSupplier shouldStop)
            throws IOException {
        ProcessBuilder builder = new ProcessBuilder(command).redirectErrorStream(true);
        // Without these, Python tools on Windows write pipes in the local code page.
        builder.environment().put("PYTHONIOENCODING", "utf-8");
        builder.environment().put("PYTHONUTF8", "1");
        Process process = builder.start();
        process.getOutputStream().close();

        AtomicBoolean stopped = new AtomicBoolean();
        Thread watcher = Thread.ofVirtual().start(() -> watch(process, shouldStop, stopped));
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                onLine.accept(line);
            }
        } catch (IOException e) {
            // the stream closed because the process ended or was killed
        }
        try {
            int exitCode = process.waitFor();
            if (stopped.get()) {
                throw new JobInterruptedException();
            }
            return exitCode;
        } catch (InterruptedException e) {
            killTree(process);
            Thread.currentThread().interrupt();
            throw new JobInterruptedException();
        } finally {
            watcher.interrupt();
        }
    }

    private static void watch(Process process, BooleanSupplier shouldStop, AtomicBoolean stopped) {
        try {
            while (process.isAlive()) {
                if (shouldStop.getAsBoolean()) {
                    stopped.set(true);
                    killTree(process);
                    return;
                }
                Thread.sleep(POLL_MILLIS);
            }
        } catch (InterruptedException ignored) {
            // the command ended on its own
        }
    }

    private static void killTree(Process process) {
        process.descendants().forEach(ProcessHandle::destroyForcibly);
        process.destroyForcibly();
    }
}
