package dev.nextube.api;

import dev.nextube.core.NextubeException;
import dev.nextube.core.ReasonCode;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Lets the page ask whether the site needs an access code and whether the one it holds is accepted. It
 * never needs the code itself to answer, which is why {@link AccessGate} lets it through.
 */
@RestController
@RequestMapping("/api")
public class AccessController {

    public record AccessStatus(boolean required, boolean granted) {
    }

    private final AccessCode access;
    private final ClientLimits limits;

    public AccessController(AccessCode access, ClientLimits limits) {
        this.access = access;
        this.limits = limits;
    }

    @GetMapping("/access")
    public AccessStatus status(@RequestHeader(name = AccessGate.ACCESS_HEADER, required = false) String code,
                               HttpServletRequest http) {
        AccessCode.Outcome outcome = access.check(code, limits.addressOf(http));
        if (outcome == AccessCode.Outcome.THROTTLED) {
            throw new NextubeException(ReasonCode.RATE_LIMITED,
                    "Too many wrong access codes. Please wait a minute and try again.");
        }
        return new AccessStatus(access.required(),
                outcome == AccessCode.Outcome.OPEN || outcome == AccessCode.Outcome.GRANTED);
    }
}
