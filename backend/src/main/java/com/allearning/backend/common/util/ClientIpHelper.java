package com.allearning.backend.common.util;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Shared Spring component to resolve the real client IP address for rate limiting and auditing.
 * <p>
 * Uses {@code TRUSTED_PROXY_HOPS} to select the correct address from {@code X-Forwarded-For},
 * guarding against client-controlled spoofing of the leftmost entry.
 * <p>
 * With hops=1 (nginx in front): takes the rightmost entry (nginx-appended real source address).
 * With hops=2 (TLS proxy + nginx): takes the second from right.
 * With hops=0 (local dev, no proxy): ignores forwarded headers entirely; uses getRemoteAddr() only.
 */
@Component
public class ClientIpHelper {

    private final int trustedProxyHops;

    public ClientIpHelper(
            @Value("${app.security.trusted-proxy-hops:1}") int trustedProxyHops
    ) {
        this.trustedProxyHops = trustedProxyHops;
    }

    /**
     * Extracts the real client IP using the configured trusted proxy hop count.
     *
     * @param request the current HTTP servlet request
     * @return the extracted IP string, or {@code "unknown"} if unavailable
     */
    public String extractClientIp(HttpServletRequest request) {
        return extractClientIp(request, trustedProxyHops);
    }

    /**
     * Extracts the real client IP, taking the Nth address from the right of {@code X-Forwarded-For},
     * where N = trustedProxyHops.
     * <ul>
     *   <li>hops=0: ignore forwarded headers entirely; return {@code getRemoteAddr()}.</li>
     *   <li>hops=1 (nginx): pick the rightmost entry (nginx-appended real source address).</li>
     *   <li>hops&gt;=len: use the leftmost remaining entry.</li>
     * </ul>
     *
     * @param request          the current HTTP servlet request
     * @param trustedProxyHops number of trusted reverse-proxy hops to skip from the right
     * @return the extracted IP string, or {@code "unknown"} if unavailable
     */
    public static String extractClientIp(HttpServletRequest request, int trustedProxyHops) {
        if (request == null) {
            return "unknown";
        }

        if (trustedProxyHops > 0) {
            String xff = request.getHeader("X-Forwarded-For");
            if (xff != null && !xff.isBlank()) {
                String[] parts = xff.split(",");
                // Pick the Nth address from the right; if fewer entries than hops, use leftmost
                int targetIndex = Math.max(0, parts.length - trustedProxyHops);
                String ip = parts[targetIndex].trim();
                if (!ip.isEmpty()) {
                    return ip;
                }
            }

            // X-Forwarded-For missing; try X-Real-IP (set by nginx alongside XFF)
            String xRealIp = request.getHeader("X-Real-IP");
            if (xRealIp != null && !xRealIp.isBlank()) {
                return xRealIp.trim();
            }
        }

        // hops=0 (dev) or no headers present: use the direct connection address
        String remoteAddr = request.getRemoteAddr();
        if (remoteAddr != null && !remoteAddr.isBlank()) {
            return remoteAddr.trim();
        }

        return "unknown";
    }
}
