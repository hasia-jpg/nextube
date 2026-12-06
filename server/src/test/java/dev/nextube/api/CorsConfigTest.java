package dev.nextube.api;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class CorsConfigTest {

    @Test
    void emptyMeansNoOrigins() {
        assertEquals(0, CorsConfig.parseOrigins(null).length);
        assertEquals(0, CorsConfig.parseOrigins("").length);
        assertEquals(0, CorsConfig.parseOrigins("  , ,").length);
    }

    @Test
    void splitsTrimsAndDropsTrailingSlashes() {
        assertArrayEquals(new String[] {"https://a.vercel.app", "http://localhost:8443"},
                CorsConfig.parseOrigins(" https://a.vercel.app/ ,http://localhost:8443 ,, "));
    }
}
