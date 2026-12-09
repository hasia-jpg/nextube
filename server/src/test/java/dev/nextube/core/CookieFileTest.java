package dev.nextube.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class CookieFileTest {

    private static String line(String domain, String name, String value) {
        return String.join("\t", domain, "TRUE", "/", "TRUE", "1893456000", name, value);
    }

    private static final String HEADER = "# Netscape HTTP Cookie File\n# This is a generated file!\n\n";

    @Test
    void keepsYoutubeAndGoogleCookiesAndDropsOtherSites() {
        String raw = HEADER
                + line(".youtube.com", "SID", "aaa") + "\n"
                + line("www.youtube.com", "PREF", "bbb") + "\n"
                + line(".google.com", "NID", "ccc") + "\n"
                + line(".example.com", "session", "secret-of-another-site") + "\n"
                + line("notyoutube.com", "x", "y") + "\n";
        CookieFile.Result result = CookieFile.clean(raw);
        assertEquals(3, result.kept());
        assertEquals(2, result.ignored());
        assertTrue(result.text().startsWith("# Netscape HTTP Cookie File\n"));
        assertTrue(result.text().contains("SID"));
        assertFalse(result.text().contains("secret-of-another-site"));
        assertFalse(result.text().contains("notyoutube.com"));
    }

    @Test
    void httpOnlyLinesAreCookiesNotComments() {
        String raw = "#HttpOnly_" + line(".youtube.com", "LOGIN_INFO", "zzz") + "\n";
        CookieFile.Result result = CookieFile.clean(raw);
        assertEquals(1, result.kept());
        assertTrue(result.text().contains("#HttpOnly_.youtube.com"));
    }

    @Test
    void acceptsWindowsLineEndingsAndABom() {
        String raw = "\uFEFF" + HEADER.replace("\n", "\r\n") + line(".youtube.com", "SID", "a") + "\r\n";
        assertEquals(1, CookieFile.clean(raw).kept());
    }

    @Test
    void allowsAnEmptyValue() {
        assertEquals(1, CookieFile.clean(line(".youtube.com", "EMPTY", "")).kept());
    }

    @Test
    void rejectsAFileWithoutYoutubeOrGoogleCookies() {
        NextubeException e = assertThrows(NextubeException.class,
                () -> CookieFile.clean(line(".example.com", "a", "b")));
        assertEquals(ReasonCode.INVALID_COOKIES, e.reason());
        assertTrue(e.getMessage().contains("no YouTube or Google cookies"));
    }

    @Test
    void rejectsTextThatIsNotACookieFile() {
        for (String raw : new String[] {null, "", "   \n", "hello world", "{\"json\": true}",
                "a\tb\tc", line(".youtube.com", "", "novalue")}) {
            NextubeException e = assertThrows(NextubeException.class, () -> CookieFile.clean(raw));
            assertEquals(ReasonCode.INVALID_COOKIES, e.reason());
        }
    }

    @Test
    void dropsMalformedFieldsAndControlCharacters() {
        String badBool = String.join("\t", ".youtube.com", "MAYBE", "/", "TRUE", "1", "a", "b");
        String badExpiry = String.join("\t", ".youtube.com", "TRUE", "/", "TRUE", "soon", "a", "b");
        String badPath = String.join("\t", ".youtube.com", "TRUE", "x", "TRUE", "1", "a", "b");
        String control = line(".youtube.com", "SID", "va\u0000lue");
        String injected = line(".youtube.com", "SID", "v") + "\u000b";
        String good = line(".youtube.com", "OK", "1");
        CookieFile.Result result = CookieFile.clean(String.join("\n", badBool, badExpiry, badPath, control,
                injected, good));
        assertEquals(1, result.kept());
        assertEquals(5, result.ignored());
        assertFalse(result.text().contains("\u0000"));
    }

    @Test
    void errorMessagesNeverContainTheFileContent() {
        String secret = "super-secret-token-value";
        NextubeException e = assertThrows(NextubeException.class,
                () -> CookieFile.clean(line(".example.com", "k", secret)));
        assertFalse(e.getMessage().contains(secret));
    }

    @Test
    void capsTheNumberOfCookies() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 2500; i++) {
            sb.append(line(".youtube.com", "c" + i, "v")).append('\n');
        }
        CookieFile.Result result = CookieFile.clean(sb.toString());
        assertEquals(2000, result.kept());
        assertEquals(500, result.ignored());
    }

    @Test
    void rejectsAVeryLongLine() {
        String longValue = "x".repeat(9000);
        assertThrows(NextubeException.class, () -> CookieFile.clean(line(".youtube.com", "a", longValue)));
    }
}
