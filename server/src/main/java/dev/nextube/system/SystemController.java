package dev.nextube.system;

import dev.nextube.core.ToolStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/system")
public class SystemController {

    private final ToolStatusService service;

    public SystemController(ToolStatusService service) {
        this.service = service;
    }

    /** yt-dlp and ffmpeg status for the Settings and Dashboard service panels (FR-41). */
    @GetMapping("/status")
    public ToolStatus status() {
        return service.status();
    }
}
