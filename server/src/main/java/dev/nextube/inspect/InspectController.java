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

    public record InspectRequest(@NotBlank @Size(max = 500) String url,
                                 boolean includeShorts,
                                 boolean includeLive) {
    }

    /** Resolve a link and return a preview with its videos (FR-1, FR-2, FR-9). */
    @PostMapping("/inspect")
    public InspectResponse inspect(@Valid @RequestBody InspectRequest request) {
        return service.inspect(request.url(), request.includeShorts(), request.includeLive());
    }
}
