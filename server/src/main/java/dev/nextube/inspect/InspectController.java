package dev.nextube.inspect;

import dev.nextube.api.ClientLimits;
import dev.nextube.core.InspectResponse;
import dev.nextube.core.SessionId;
import dev.nextube.storage.CookieStore;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class InspectController {

    private final InspectService service;
    private final ClientLimits limits;
    private final CookieStore cookies;

    public InspectController(InspectService service, ClientLimits limits, CookieStore cookies) {
        this.service = service;
        this.limits = limits;
        this.cookies = cookies;
    }

    /**
     * Only {@code url} is required. The flags are boxed so that a missing field is null (treated as
     * false) instead of failing JSON parsing, which Jackson 3 does for missing primitives.
     */
    public record InspectRequest(@NotBlank @Size(max = 500) String url,
                                 Boolean includeShorts,
                                 Boolean includeLive) {
    }

    /** Resolve a link and return a preview with its videos (FR-1, FR-2, FR-9). */
    @PostMapping("/inspect")
    public InspectResponse inspect(@RequestHeader(name = "X-Nextube-Session", required = false) String session,
                                   @Valid @RequestBody InspectRequest request, HttpServletRequest http) {
        limits.checkInspect(http);
        boolean shorts = Boolean.TRUE.equals(request.includeShorts());
        boolean live = Boolean.TRUE.equals(request.includeLive());
        // A session is optional here. With one, the visitor's cookies (if any) are used for this lookup so
        // an age-restricted or members-only playlist can be previewed. yt-dlp rewrites the file it is
        // given, so it gets a private copy that is removed afterwards, whatever happens.
        Optional<String> owner = SessionId.parse(session);
        Path copy = null;
        try {
            if (owner.isPresent()) {
                Path temp = Files.createTempFile("nextube-inspect-", ".txt");
                if (cookies.copyTo(owner.get(), temp)) {
                    copy = temp;
                } else {
                    Files.deleteIfExists(temp);
                }
            }
            return service.inspect(request.url(), shorts, live, copy);
        } catch (IOException e) {
            return service.inspect(request.url(), shorts, live, null); // no temp file: look up without cookies
        } finally {
            if (copy != null) {
                try {
                    Files.deleteIfExists(copy);
                } catch (IOException e) {
                    // a stray temp file in the system temp folder; nothing else to do
                }
            }
        }
    }
}
