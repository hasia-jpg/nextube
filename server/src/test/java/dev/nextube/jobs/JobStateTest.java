package dev.nextube.jobs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class JobStateTest {

    @Test
    void jsonNamesMatchTheFrontend() {
        assertEquals("queued", JobState.QUEUED.json());
        assertEquals("running", JobState.RUNNING.json());
        assertEquals("paused", JobState.PAUSED.json());
        assertEquals("completed", JobState.COMPLETED.json());
        assertEquals("failed", JobState.FAILED.json());
        assertEquals("cancelled", JobState.CANCELLED.json());
    }

    @Test
    void terminalStates() {
        for (String s : new String[] {"completed", "failed", "cancelled"}) {
            assertTrue(JobState.isTerminal(s), s);
        }
        for (String s : new String[] {"queued", "running", "paused", "", "nonsense"}) {
            assertFalse(JobState.isTerminal(s), s);
        }
    }
}
