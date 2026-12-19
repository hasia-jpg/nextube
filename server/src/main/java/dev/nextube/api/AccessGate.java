package dev.nextube.api;

import dev.nextube.core.NextubeException;
import dev.nextube.core.ReasonCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Refuses every API call that does not carry the access code, when one is configured. Registered on
 * {@code /api/**} by {@link AccessGateConfig}.
 *
 * <p>It is an interceptor rather than a servlet filter on purpose: a refusal is thrown as an ordinary
 * {@link NextubeException}, so the usual error handler writes it in the usual shape, and CORS headers are
 * already on the response (a filter's answer would reach a browser on another site as an opaque network
 * error).
 *
 * <p>Always let through: preflight ({@code OPTIONS}) requests, {@code /api/access} (it is how the page
 * asks whether a code is needed) and {@code /api/files/**} (the signed link is the permission, and a
 * browser download cannot send a header). Anything outside {@code /api} is not covered, so the health
 * check keeps working.
 *
 * <p>The code travels in the {@code X-Nextube-Access} header. The live-events stream is an
 * {@code EventSource}, which cannot set headers, so for that one URL the {@code access} query parameter
 * is accepted too.
 */
@Component
public class AccessGate implements HandlerInterceptor {

    public static final String ACCESS_HEADER = "X-Nextube-Access";

    private static final Pattern EVENTS_PATH = Pattern.compile("^/api/jobs/[^/]+/events$");

    private final AccessCode access;
    private final ClientLimits limits;

    public AccessGate(AccessCode access, ClientLimits limits) {
        this.access = access;
        this.limits = limits;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!access.required() || exempt(request)) {
            return true;
        }
        switch (access.check(presentedCode(request), limits.addressOf(request))) {
            case OPEN, GRANTED -> {
                return true;
            }
            case THROTTLED -> throw new NextubeException(ReasonCode.RATE_LIMITED,
                    "Too many wrong access codes. Please wait a minute and try again.");
            default -> throw new NextubeException(ReasonCode.ACCESS_REQUIRED);
        }
    }

    private static boolean exempt(HttpServletRequest request) {
        String path = request.getRequestURI();
        return !path.startsWith("/api/")
                || "OPTIONS".equalsIgnoreCase(request.getMethod())
                || path.equals("/api/access")
                || path.startsWith("/api/files/");
    }

    /** The code from the header, or, for the events stream only, from the query parameter. */
    static String presentedCode(HttpServletRequest request) {
        String header = request.getHeader(ACCESS_HEADER);
        if (header != null && !header.isBlank()) {
            return header;
        }
        if ("GET".equalsIgnoreCase(request.getMethod()) && EVENTS_PATH.matcher(request.getRequestURI()).matches()) {
            return request.getParameter("access");
        }
        return null;
    }
}
