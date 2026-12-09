package dev.nextube.api;

import dev.nextube.core.CookieFile;
import dev.nextube.core.NextubeException;
import dev.nextube.core.ReasonCode;
import dev.nextube.core.SessionId;
import dev.nextube.storage.CookieStore;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * The visitor's cookies.txt, for age-restricted and members-only videos. It belongs to the anonymous
 * session, is cleaned of everything but YouTube and Google cookies, expires on its own, and can be deleted
 * at any time. The body of an upload is never logged and never echoed back.
 */
@RestController
@RequestMapping("/api/cookies")
public class CookiesController {

    private static final String SESSION_HEADER = "X-Nextube-Session";

    /** What the browser may know: whether a file is stored, not what is in it. */
    public record CookiesView(boolean present, Integer count, String savedAt, String expiresAt, Integer ignored) {
        static CookiesView none() {
            return new CookiesView(false, null, null, null, null);
        }

        static CookiesView of(CookieStore.Status status, Integer ignored) {
            return new CookiesView(true, status.count(), status.savedAt().toString(),
                    status.expiresAt().toString(), ignored);
        }
    }

    private final CookieStore store;
    private final ClientLimits limits;

    public CookiesController(CookieStore store, ClientLimits limits) {
        this.store = store;
        this.limits = limits;
    }

    @GetMapping
    public CookiesView get(@RequestHeader(name = SESSION_HEADER, required = false) String session) {
        String owner = SessionId.require(session, null);
        return store.status(owner).map(s -> CookiesView.of(s, null)).orElseGet(CookiesView::none);
    }

    /** The request body is the file's text (plain text, not JSON). */
    @PutMapping
    public CookiesView put(@RequestHeader(name = SESSION_HEADER, required = false) String session,
                           HttpServletRequest http) {
        String owner = SessionId.require(session, null);
        limits.checkCreate(http);
        String raw = readBody(http);
        CookieFile.Result cleaned = CookieFile.clean(raw);
        CookieStore.Status status = store.save(owner, cleaned.text(), cleaned.kept());
        return CookiesView.of(status, cleaned.ignored());
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@RequestHeader(name = SESSION_HEADER, required = false) String session) {
        store.delete(SessionId.require(session, null));
    }

    private static String readBody(HttpServletRequest http) {
        String tooBig = "The file is too large. A cookies.txt is normally well under "
                + (CookieFile.MAX_BYTES / 1024) + " KB.";
        if (http.getContentLengthLong() > CookieFile.MAX_BYTES) {
            throw new NextubeException(ReasonCode.INVALID_COOKIES, tooBig);
        }
        try {
            byte[] bytes = http.getInputStream().readNBytes(CookieFile.MAX_BYTES + 1);
            if (bytes.length > CookieFile.MAX_BYTES) {
                throw new NextubeException(ReasonCode.INVALID_COOKIES, tooBig);
            }
            return new String(bytes, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read the upload", e);
        }
    }
}
