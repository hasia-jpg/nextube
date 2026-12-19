package dev.nextube.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The access gate in front of real controllers, without starting the whole application: the interceptor,
 * the status endpoint and the error handler are wired by hand around a few stand-in endpoints.
 */
class AccessGateTest {

    @RestController
    static class Probe {
        @GetMapping("/api/ping")
        String ping() {
            return "pong";
        }

        @PostMapping("/api/jobs")
        String create() {
            return "created";
        }

        @GetMapping("/api/jobs/{id}/events")
        String events(@PathVariable String id) {
            return "events";
        }

        @GetMapping("/api/files/{token}")
        String file(@PathVariable String token) {
            return "file";
        }

        @GetMapping("/health")
        String health() {
            return "up";
        }
    }

    private static MockMvc server(String code, int wrongPerMinute) {
        AccessCode access = new AccessCode(code, wrongPerMinute);
        ClientLimits limits = new ClientLimits(30, 10, false);
        return MockMvcBuilders.standaloneSetup(new Probe(), new AccessController(access, limits))
                .addMappedInterceptors(new String[] {"/api/**"}, new AccessGate(access, limits))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    private static MockMvc server(String code) {
        return server(code, 10);
    }

    private static MockHttpServletResponse call(MockMvc mvc, MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request).andReturn().getResponse();
    }

    private static MockHttpServletRequestBuilder from(MockHttpServletRequestBuilder request, String address) {
        return request.with(r -> {
            r.setRemoteAddr(address);
            return r;
        });
    }

    // ---- open site -------------------------------------------------------------------------------------

    @Test
    void withoutACodeEverythingIsOpenAndTheStatusSaysSo() throws Exception {
        MockMvc mvc = server("");
        assertEquals(200, call(mvc, get("/api/ping")).getStatus());
        assertEquals(200, call(mvc, post("/api/jobs")).getStatus());
        MockHttpServletResponse status = call(mvc, get("/api/access"));
        assertEquals(200, status.getStatus());
        assertTrue(status.getContentAsString().contains("\"required\":false"), status.getContentAsString());
        assertTrue(status.getContentAsString().contains("\"granted\":true"), status.getContentAsString());
    }

    // ---- closed site -----------------------------------------------------------------------------------

    @Test
    void withACodeACallWithoutItIsRefusedInTheUsualErrorShape() throws Exception {
        MockHttpServletResponse response = call(server("secret"), get("/api/ping"));
        assertEquals(401, response.getStatus());
        assertTrue(response.getContentType().startsWith("application/json"), response.getContentType());
        String body = response.getContentAsString();
        assertTrue(body.contains("\"code\":\"access_required\""), body);
        assertTrue(body.contains("\"message\""), body);
    }

    @Test
    void aWrongCodeIsRefusedAndTheRightOneLetsTheCallThrough() throws Exception {
        MockMvc mvc = server("secret");
        assertEquals(401, call(mvc, get("/api/ping").header(AccessGate.ACCESS_HEADER, "wrong")).getStatus());
        MockHttpServletResponse ok = call(mvc, get("/api/ping").header(AccessGate.ACCESS_HEADER, "secret"));
        assertEquals(200, ok.getStatus());
        assertEquals("pong", ok.getContentAsString());
        assertEquals(200, call(mvc, post("/api/jobs").header(AccessGate.ACCESS_HEADER, "secret")).getStatus());
        assertEquals(401, call(mvc, post("/api/jobs")).getStatus());
    }

    @Test
    void theStatusEndpointNeedsNoCodeAndReportsWhetherTheOneHeldIsAccepted() throws Exception {
        MockMvc mvc = server("secret");
        String none = call(mvc, get("/api/access")).getContentAsString();
        assertTrue(none.contains("\"required\":true") && none.contains("\"granted\":false"), none);
        String wrong = call(mvc, get("/api/access").header(AccessGate.ACCESS_HEADER, "nope")).getContentAsString();
        assertTrue(wrong.contains("\"required\":true") && wrong.contains("\"granted\":false"), wrong);
        String right = call(mvc, get("/api/access").header(AccessGate.ACCESS_HEADER, "secret")).getContentAsString();
        assertTrue(right.contains("\"required\":true") && right.contains("\"granted\":true"), right);
    }

    @Test
    void signedFileLinksPreflightRequestsAndPagesOutsideTheApiNeedNoCode() throws Exception {
        MockMvc mvc = server("secret");
        assertEquals(200, call(mvc, get("/api/files/some-token")).getStatus());
        assertNotEquals(401, call(mvc, options("/api/ping")).getStatus());
        assertEquals(200, call(mvc, get("/health")).getStatus());
    }

    // ---- the code in the address -----------------------------------------------------------------------

    @Test
    void theEventStreamMayCarryTheCodeInTheAddressButNothingElseMay() throws Exception {
        MockMvc mvc = server("secret");
        assertEquals(200, call(mvc, get("/api/jobs/abc123/events").param("access", "secret")).getStatus());
        assertEquals(401, call(mvc, get("/api/jobs/abc123/events").param("access", "wrong")).getStatus());
        assertEquals(401, call(mvc, get("/api/jobs/abc123/events")).getStatus());
        // any other call ignores the query parameter, so a code in a pasted link is useless elsewhere
        assertEquals(401, call(mvc, get("/api/ping").param("access", "secret")).getStatus());
        assertEquals(401, call(mvc, post("/api/jobs").param("access", "secret")).getStatus());
    }

    // ---- guessing --------------------------------------------------------------------------------------

    @Test
    void tooManyWrongCodesLockAnAddressOutWithATooManyRequestsAnswer() throws Exception {
        MockMvc mvc = server("secret", 3);
        for (int i = 0; i < 3; i++) {
            assertEquals(401, call(mvc, from(get("/api/ping").header(AccessGate.ACCESS_HEADER, "g" + i), "10.0.0.9"))
                    .getStatus());
        }
        MockHttpServletResponse locked = call(mvc,
                from(get("/api/ping").header(AccessGate.ACCESS_HEADER, "g3"), "10.0.0.9"));
        assertEquals(429, locked.getStatus());
        assertTrue(locked.getContentAsString().contains("\"code\":\"rate_limited\""), locked.getContentAsString());
        // the right code is refused while locked out, on the gate and on the status endpoint
        assertEquals(429, call(mvc, from(get("/api/ping").header(AccessGate.ACCESS_HEADER, "secret"), "10.0.0.9"))
                .getStatus());
        MockHttpServletResponse status = call(mvc,
                from(get("/api/access").header(AccessGate.ACCESS_HEADER, "secret"), "10.0.0.9"));
        assertEquals(429, status.getStatus());
        assertTrue(status.getContentAsString().contains("\"code\":\"rate_limited\""), status.getContentAsString());
        // somebody else is not affected
        assertEquals(200, call(mvc, from(get("/api/ping").header(AccessGate.ACCESS_HEADER, "secret"), "10.0.0.10"))
                .getStatus());
    }

    @Test
    void aVisitorWhoSendsNoCodeAtAllIsNeverLockedOut() throws Exception {
        MockMvc mvc = server("secret", 2);
        for (int i = 0; i < 15; i++) {
            assertEquals(401, call(mvc, from(get("/api/ping"), "10.0.0.5")).getStatus());
        }
        assertEquals(200, call(mvc, from(get("/api/ping").header(AccessGate.ACCESS_HEADER, "secret"), "10.0.0.5"))
                .getStatus());
    }
}
