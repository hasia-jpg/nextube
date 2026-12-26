package dev.nextube.api;

import dev.nextube.core.NextubeException;
import dev.nextube.core.RateLimiter;
import dev.nextube.core.ReasonCode;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Per-address request limits for the expensive calls: looking a link up, creating a job and
 * searching transcripts. With no
 * accounts this is what stops one visitor from flooding the server.
 *
 * <p>Behind a proxy (Vercel, a container host) every request arrives from the proxy's address, so the
 * real address is read from {@code X-Forwarded-For} when {@code nextube.limits.trust-forwarded-for} is
 * true. Turn that on only when a proxy you control sets the header: a client talking to the server
 * directly can send any value and so slip past the limit.
 */
@Component
public class ClientLimits {

    private static final Pattern IPV4 = Pattern.compile("^(\\d{1,3}\\.){3}\\d{1,3}$");
    /** Hex digits, colons and dots, with at least one colon: so words such as "bad" or "face" do not pass. */
    private static final Pattern IPV6 = Pattern.compile("^(?=.*:)[0-9A-Fa-f:.]{2,45}$");

    /** A transcript search reads many files, so it has a limit of its own. */
    static final int SEARCHES_PER_MINUTE = 30;

    private final RateLimiter inspectLimiter;
    private final RateLimiter createLimiter;
    private final RateLimiter searchLimiter = new RateLimiter(SEARCHES_PER_MINUTE, Duration.ofMinutes(1));
    private final boolean trustForwardedFor;

    public ClientLimits(
            @Value("${nextube.limits.inspect-per-minute:30}") int inspectPerMinute,
            @Value("${nextube.limits.jobs-per-minute:10}") int jobsPerMinute,
            @Value("${nextube.limits.trust-forwarded-for:false}") boolean trustForwardedFor) {
        this.inspectLimiter = new RateLimiter(inspectPerMinute, Duration.ofMinutes(1));
        this.createLimiter = new RateLimiter(jobsPerMinute, Duration.ofMinutes(1));
        this.trustForwardedFor = trustForwardedFor;
    }

    /** @throws NextubeException {@link ReasonCode#RATE_LIMITED} when this address looked up too many links */
    public void checkInspect(HttpServletRequest request) {
        check(inspectLimiter, request);
    }

    /** @throws NextubeException {@link ReasonCode#RATE_LIMITED} when this address created too many jobs */
    public void checkCreate(HttpServletRequest request) {
        check(createLimiter, request);
    }

    /** @throws NextubeException {@link ReasonCode#RATE_LIMITED} when this address searched too often */
    public void checkSearch(HttpServletRequest request) {
        check(searchLimiter, request);
    }

    /** The address this request counts against (see the class comment on proxies). */
    public String addressOf(HttpServletRequest request) {
        return clientAddress(request.getRemoteAddr(), request.getHeader("X-Forwarded-For"), trustForwardedFor);
    }

    private void check(RateLimiter limiter, HttpServletRequest request) {
        String address = clientAddress(request.getRemoteAddr(), request.getHeader("X-Forwarded-For"),
                trustForwardedFor);
        if (!limiter.tryAcquire(address)) {
            throw new NextubeException(ReasonCode.RATE_LIMITED);
        }
    }

    /**
     * The address to count requests against: the first entry of {@code X-Forwarded-For} when trusted and
     * well-formed, otherwise the address the connection came from.
     */
    static String clientAddress(String remoteAddr, String forwardedFor, boolean trustForwardedFor) {
        String fallback = remoteAddr == null || remoteAddr.isBlank() ? "unknown" : remoteAddr;
        if (!trustForwardedFor || forwardedFor == null) {
            return fallback;
        }
        String first = forwardedFor.split(",", 2)[0].strip();
        boolean looksLikeAddress = IPV4.matcher(first).matches() || IPV6.matcher(first).matches();
        return looksLikeAddress ? first : fallback;
    }
}
