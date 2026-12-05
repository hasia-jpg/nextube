package dev.nextube.process;

import java.io.IOException;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Runs a long command and hands over its output line by line. Exists so tests need no real tools. */
public interface CommandExecutor {

    /**
     * @param onLine     receives every output line (standard output and error together) as it appears
     * @param shouldStop polled while the command runs; when it turns true the command is killed
     * @return the exit code
     * @throws IOException                           when the command cannot be started
     * @throws dev.nextube.core.JobInterruptedException when it was stopped through {@code shouldStop}
     */
    int run(List<String> command, Consumer<String> onLine, BooleanSupplier shouldStop) throws IOException;
}
