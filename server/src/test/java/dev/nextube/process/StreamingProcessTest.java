package dev.nextube.process;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import dev.nextube.core.JobInterruptedException;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;

/** Uses the POSIX shell, so these are skipped on Windows. */
class StreamingProcessTest {

    private static void needsShell() {
        assumeTrue(!System.getProperty("os.name").toLowerCase().contains("win"), "needs sh");
    }

    @Test
    void deliversLinesFromBothStreamsAndTheExitCode() throws IOException {
        needsShell();
        List<String> lines = new ArrayList<>();
        int exit = new StreamingProcess().run(
                List.of("sh", "-c", "echo out1; echo err1 1>&2; echo out2; exit 3"), lines::add, () -> false);
        assertEquals(3, exit);
        assertEquals(3, lines.size());
        assertTrue(lines.containsAll(List.of("out1", "err1", "out2")));
    }

    @Test
    void readsUtf8() throws IOException {
        needsShell();
        List<String> lines = new ArrayList<>();
        new StreamingProcess().run(List.of("sh", "-c", "printf 'caf\\303\\251 \\360\\237\\220\\215\\n'"), lines::add, () -> false);
        assertEquals(List.of("café 🐍"), lines);
    }

    @Test
    void stopKillsTheProcessTreeQuickly() throws IOException {
        needsShell();
        AtomicBoolean stop = new AtomicBoolean();
        Thread.ofVirtual().start(() -> {
            try {
                Thread.sleep(500);
            } catch (InterruptedException ignored) {
                // test ends
            }
            stop.set(true);
        });
        long start = System.nanoTime();
        assertThrows(JobInterruptedException.class, () -> new StreamingProcess().run(
                List.of("sh", "-c", "echo started; sleep 30; echo never"), l -> { }, stop::get));
        assertTrue((System.nanoTime() - start) / 1_000_000 < 5_000, "should stop long before sleep 30 ends");
    }

    @Test
    void reportsAProgramThatCannotStart() {
        assertThrows(IOException.class, () -> new StreamingProcess().run(
                List.of("definitely-not-a-real-program-xyz"), l -> { }, () -> false));
    }
}
