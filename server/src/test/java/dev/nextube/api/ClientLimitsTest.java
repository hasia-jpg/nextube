package dev.nextube.api;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class ClientLimitsTest {

    @Test
    void usesTheConnectionAddressUnlessTheHeaderIsTrusted() {
        assertEquals("10.0.0.1", ClientLimits.clientAddress("10.0.0.1", "203.0.113.7", false));
        assertEquals("203.0.113.7", ClientLimits.clientAddress("10.0.0.1", "203.0.113.7", true));
    }

    @Test
    void takesTheFirstEntryOfAForwardedChain() {
        assertEquals("203.0.113.7",
                ClientLimits.clientAddress("10.0.0.1", " 203.0.113.7 , 198.51.100.2, 10.0.0.1", true));
        assertEquals("2001:db8::1", ClientLimits.clientAddress("10.0.0.1", "2001:db8::1", true));
    }

    @Test
    void ignoresAHeaderThatIsNotAnAddress() {
        assertEquals("10.0.0.1", ClientLimits.clientAddress("10.0.0.1", "not-an-ip", true));
        assertEquals("10.0.0.1", ClientLimits.clientAddress("10.0.0.1", "'; drop table", true));
        assertEquals("10.0.0.1", ClientLimits.clientAddress("10.0.0.1", "bad", true));   // only hex letters
        assertEquals("10.0.0.1", ClientLimits.clientAddress("10.0.0.1", "deadbeef", true));
        assertEquals("10.0.0.1", ClientLimits.clientAddress("10.0.0.1", "1.2.3", true));
        assertEquals("10.0.0.1", ClientLimits.clientAddress("10.0.0.1", "1.2.3.4.5", true));
        assertEquals("10.0.0.1", ClientLimits.clientAddress("10.0.0.1", "", true));
        assertEquals("10.0.0.1", ClientLimits.clientAddress("10.0.0.1", null, true));
    }

    @Test
    void neverReturnsNull() {
        assertEquals("unknown", ClientLimits.clientAddress(null, null, false));
        assertEquals("unknown", ClientLimits.clientAddress(" ", "bad", true));
    }
}
