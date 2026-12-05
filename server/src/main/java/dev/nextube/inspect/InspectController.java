package dev.nextube.inspect;

import dev.nextube.core.InspectResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class InspectController {

    private final InspectService service;

    public InspectController(InspectService service) {
        this.service = service;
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
    public InspectResponse inspect(@Valid @RequestBody InspectRequest request) {
        return service.inspect(request.url(),
                Boolean.TRUE.equals(request.includeShorts()),
                Boolean.TRUE.equals(request.includeLive()));
    }
}
