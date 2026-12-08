package dev.nextube.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ContentDispositionsTest {

    @Test
    void plainNamesAreKept() {
        assertEquals("attachment; filename=\"a b [x].mp3\"; filename*=UTF-8''a%20b%20%5Bx%5D.mp3",
                ContentDispositions.attachment("a b [x].mp3"));
    }

    @Test
    void nonAsciiGetsAnExactEncodedNameAndASafeFallback() {
        String header = ContentDispositions.attachment("日本語 🐍.mp3");
        assertTrue(header.startsWith("attachment; filename=\"___ _.mp3\""), header);
        assertTrue(header.endsWith("filename*=UTF-8''%E6%97%A5%E6%9C%AC%E8%AA%9E%20%F0%9F%90%8D.mp3"), header);
    }

    @Test
    void aFileNameCannotInjectHeaderFields() {
        String header = ContentDispositions.attachment("evil\"; filename=\"x\r\nSet-Cookie: a=b\n.mp3");
        assertFalse(header.contains("\r"));
        assertFalse(header.contains("\n"));
        String plain = header.substring(header.indexOf('"') + 1, header.indexOf("\"; filename*"));
        assertFalse(plain.contains("\""));
        assertFalse(plain.contains(";"));
        assertEquals(1, header.split("filename\\*=").length - 1);
    }

    @Test
    void anEmptyNameBecomesAGenericOne() {
        assertTrue(ContentDispositions.attachment("").contains("filename=\"download\""));
        assertTrue(ContentDispositions.attachment(null).contains("filename=\"download\""));
    }
}
