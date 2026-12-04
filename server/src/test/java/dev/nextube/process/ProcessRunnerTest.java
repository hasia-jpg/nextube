package dev.nextube.process;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;

class ProcessRunnerTest {

    private static String java() {
        return Path.of(System.getProperty("java.home"), "bin", "java").toString();
    }

    @Test
    void capturesOutputAndExitCode() throws Exception {
        ProcessRunner.Result result = ProcessRunner.run(List.of(java(), "-version"), Duration.ofSeconds(30));
        assertEquals(0, result.exitCode());
        assertTrue(result.stderr().toLowerCase().contains("version"), "java -version prints to stderr");
    }

    @Test
    void reportsNonZeroExit() throws Exception {
        ProcessRunner.Result result = ProcessRunner.run(
                List.of(java(), "--definitely-not-an-option"), Duration.ofSeconds(30));
        assertTrue(result.exitCode() != 0);
        assertTrue(!result.stderr().isBlank());
    }

    @Test
    void missingProgramIsAnIoException() {
        assertThrows(IOException.class,
                () -> ProcessRunner.run(List.of("definitely-not-a-real-program-xyz"), Duration.ofSeconds(5)));
    }

    @Test
    void timesOutAndKillsSlowProcess() {
        assumeTrue(!System.getProperty("os.name").toLowerCase().contains("win"), "needs a Unix sleep command");
        long start = System.nanoTime();
        assertThrows(TimeoutException.class,
                () -> ProcessRunner.run(List.of("sleep", "30"), Duration.ofMillis(500)));
        assertTrue(Duration.ofNanos(System.nanoTime() - start).toSeconds() < 10, "should not wait for the process");
    }
}
