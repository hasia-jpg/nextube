package dev.nextube.download;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.nextube.core.JobInterruptedException;
import dev.nextube.core.ReasonCode;
import dev.nextube.download.Retries.Failure;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class RetriesTest {

    private static final class Ctx implements DownloadContext {
        final List<String> logs = new ArrayList<>();
        boolean stop;

        @Override
        public void log(String message) {
            logs.add(message);
        }

        @Override
        public void progress(double percent, String speed, String eta) {
        }

        @Override
        public boolean shouldStop() {
            return stop;
        }
    }

    /** Records the pauses instead of waiting. */
    private static final class Pauses implements Sleeper {
        final List<Long> waits = new ArrayList<>();

        @Override
        public void sleep(long millis, java.util.function.BooleanSupplier shouldStop) {
            waits.add(millis);
        }
    }

    /** Fails with the given reasons in turn, then succeeds with "ok". */
    private static Retries.Attempt<String> failingThenOk(int[] calls, ReasonCode... failures) {
        return () -> {
            int n = calls[0]++;
            if (n < failures.length) {
                throw new Failure(failures[n], "failure " + n);
            }
            return "ok";
        };
    }

    @Test
    void anImmediateSuccessMakesOneCallAndNeverWaits() {
        Pauses pauses = new Pauses();
        int[] calls = {0};
        Retries.Outcome<String> o = Retries.run(3, 1000, "[x]", new Ctx(), pauses, failingThenOk(calls));
        assertEquals("ok", o.value);
        assertTrue(o.succeeded());
        assertEquals(1, calls[0]);
        assertTrue(pauses.waits.isEmpty());
    }

    @Test
    void temporaryFailuresAreRetriedWithDoublingPausesAndAnEarlierFailureIsForgottenOnSuccess() {
        Pauses pauses = new Pauses();
        Ctx ctx = new Ctx();
        int[] calls = {0};
        Retries.Outcome<String> o = Retries.run(3, 1000, "[x]", ctx, pauses,
                failingThenOk(calls, ReasonCode.BLOCKED, ReasonCode.TIMEOUT, ReasonCode.ERROR));
        assertEquals("ok", o.value);
        assertEquals(null, o.reason, "a recovered video carries no failure");
        assertEquals(null, o.detail);
        assertEquals(4, calls[0]);
        assertEquals(List.of(2000L, 4000L, 8000L), pauses.waits);
        assertEquals(3, ctx.logs.size());
        assertEquals("[x] blocked; trying again in 2 s (1/3)", ctx.logs.get(0));
        assertEquals("[x] timeout; trying again in 4 s (2/3)", ctx.logs.get(1));
    }

    @Test
    void thePauseIsCappedAtThirtySeconds() {
        Pauses pauses = new Pauses();
        int[] calls = {0};
        Retries.run(6, 10_000, "[x]", new Ctx(), pauses,
                failingThenOk(calls, ReasonCode.BLOCKED, ReasonCode.BLOCKED, ReasonCode.BLOCKED, ReasonCode.BLOCKED));
        assertEquals(List.of(20_000L, 30_000L, 30_000L, 30_000L), pauses.waits);
        assertEquals(30_000L, Retries.MAX_BACKOFF_MILLIS);
    }

    @Test
    void aPermanentFailureEndsAtOnceWithItsReasonAndNoWaiting() {
        for (ReasonCode permanent : new ReasonCode[] {ReasonCode.PRIVATE, ReasonCode.UNAVAILABLE,
                ReasonCode.AGE_RESTRICTED, ReasonCode.MEMBERS_ONLY}) {
            Pauses pauses = new Pauses();
            int[] calls = {0};
            Retries.Outcome<String> o = Retries.run(5, 1000, "[x]", new Ctx(), pauses,
                    failingThenOk(calls, permanent));
            assertEquals(null, o.value, permanent.toString());
            assertFalse(o.succeeded());
            assertEquals(permanent, o.reason);
            assertEquals("failure 0", o.detail);
            assertEquals(1, calls[0], permanent + " is not retried");
            assertTrue(pauses.waits.isEmpty());
        }
    }

    @Test
    void whenEveryTryFailsTheLastFailureIsReportedAfterExactlyRetriesPlusOneCalls() {
        Pauses pauses = new Pauses();
        int[] calls = {0};
        Retries.Outcome<String> o = Retries.run(2, 1000, "[x]", new Ctx(), pauses,
                failingThenOk(calls, ReasonCode.BLOCKED, ReasonCode.TIMEOUT, ReasonCode.ERROR, ReasonCode.BLOCKED));
        assertEquals(3, calls[0]);
        assertEquals(null, o.value);
        assertEquals(ReasonCode.ERROR, o.reason, "the last failure, not the first");
        assertEquals("failure 2", o.detail);
        assertEquals(2, pauses.waits.size());
    }

    @Test
    void zeroRetriesMeansOneTryAndNoWait() {
        Pauses pauses = new Pauses();
        int[] calls = {0};
        Retries.Outcome<String> o = Retries.run(0, 1000, "[x]", new Ctx(), pauses, failingThenOk(calls, ReasonCode.BLOCKED));
        assertEquals(1, calls[0]);
        assertEquals(ReasonCode.BLOCKED, o.reason);
        assertTrue(pauses.waits.isEmpty());
    }

    @Test
    void cancellingDuringAPauseStopsTheJobInsteadOfTryingAgain() {
        int[] calls = {0};
        Sleeper interrupting = (millis, stop) -> {
            throw new JobInterruptedException();
        };
        assertThrows(JobInterruptedException.class, () -> Retries.run(3, 1000, "[x]", new Ctx(), interrupting,
                failingThenOk(calls, ReasonCode.BLOCKED, ReasonCode.BLOCKED)));
        assertEquals(1, calls[0], "no further attempt after the interruption");
    }

    @Test
    void onlyBlockedTimeoutAndGenericErrorsCountAsTemporary() {
        List<ReasonCode> temporary = new ArrayList<>();
        for (ReasonCode r : ReasonCode.values()) {
            if (Retries.isTemporary(r)) {
                temporary.add(r);
            }
        }
        assertEquals(java.util.Set.of(ReasonCode.BLOCKED, ReasonCode.TIMEOUT, ReasonCode.ERROR),
                new java.util.HashSet<>(temporary));
        assertEquals(3, temporary.size());
    }
}
