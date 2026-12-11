package dev.nextube.jobs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.nextube.core.NextubeException;
import dev.nextube.core.ReasonCode;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class JobsControllerTest {

    @Test
    void videoIdsAreCheckedAndDeduplicatedInOrder() {
        assertEquals(List.of("AAAAAAAAAAA", "BBBBBBBBBBB"),
                JobsController.distinctIds(List.of("AAAAAAAAAAA", "BBBBBBBBBBB", "AAAAAAAAAAA")));
    }

    @Test
    void badOrMissingIdsAreRefused() {
        for (List<String> bad : List.of(List.<String>of(), List.of("short"), List.of("--exec=evil-"),
                List.of("AAAAAAAAAAA", "has space!!"), Arrays.asList("AAAAAAAAAAA", null))) {
            NextubeException e = assertThrows(NextubeException.class, () -> JobsController.distinctIds(bad));
            assertEquals(ReasonCode.INVALID_OPTIONS, e.reason());
        }
        assertThrows(NextubeException.class, () -> JobsController.distinctIds(null));
    }
}
