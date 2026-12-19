package dev.nextube.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.nextube.api.AccessCode.Outcome;
import org.junit.jupiter.api.Test;

class AccessCodeTest {

    @Test
    void noCodeMeansTheSiteIsOpen() {
        for (String empty : new String[] {null, "", "   "}) {
            AccessCode open = new AccessCode(empty, 10);
            assertFalse(open.required());
            assertEquals(Outcome.OPEN, open.check(null, "a"));
            assertEquals(Outcome.OPEN, open.check("anything", "a"));
        }
    }

    @Test
    void theRightCodeIsGrantedAndSurroundingSpacesDoNotMatter() {
        AccessCode access = new AccessCode("  open-sesame ", 10);
        assertTrue(access.required());
        assertEquals(Outcome.GRANTED, access.check("open-sesame", "a"));
        assertEquals(Outcome.GRANTED, access.check("  open-sesame\n", "a"));
    }

    @Test
    void aWrongCodeOrOneOfAnotherLengthIsRefused() {
        AccessCode access = new AccessCode("open-sesame", 10);
        assertEquals(Outcome.WRONG, access.check("open-sesamE", "a"));
        assertEquals(Outcome.WRONG, access.check("open", "a"));
        assertEquals(Outcome.WRONG, access.check("open-sesame-and-more", "a"));
    }

    @Test
    void sendingNothingIsMissingAndIsNeverCountedAsAGuess() {
        AccessCode access = new AccessCode("secret", 2);
        for (int i = 0; i < 20; i++) {
            assertEquals(Outcome.MISSING, access.check(i % 2 == 0 ? null : "  ", "a"));
        }
        assertEquals(Outcome.GRANTED, access.check("secret", "a"), "still not locked out");
    }

    @Test
    void tooManyWrongCodesLockTheAddressOutEvenForTheRightCode() {
        AccessCode access = new AccessCode("secret", 3);
        for (int i = 0; i < 3; i++) {
            assertEquals(Outcome.WRONG, access.check("guess" + i, "10.0.0.1"));
        }
        assertEquals(Outcome.THROTTLED, access.check("guess3", "10.0.0.1"));
        assertEquals(Outcome.THROTTLED, access.check("secret", "10.0.0.1"), "the right code is refused too");
    }

    @Test
    void aLockoutOnlyAffectsTheAddressThatEarnedIt() {
        AccessCode access = new AccessCode("secret", 1);
        assertEquals(Outcome.WRONG, access.check("nope", "10.0.0.1"));
        assertEquals(Outcome.THROTTLED, access.check("nope", "10.0.0.1"));
        assertEquals(Outcome.GRANTED, access.check("secret", "10.0.0.2"));
    }

    @Test
    void rightCodesDoNotUseUpTheWrongCodeAllowance() {
        AccessCode access = new AccessCode("secret", 2);
        for (int i = 0; i < 50; i++) {
            assertEquals(Outcome.GRANTED, access.check("secret", "10.0.0.1"));
        }
        assertEquals(Outcome.WRONG, access.check("nope", "10.0.0.1"));
    }
}
