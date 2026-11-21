package com.allearning.backend.auth;

import com.allearning.backend.common.util.ClientIpHelper;
import com.allearning.backend.communication.exception.RateLimitExceededException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory sliding-window rate limiter for public authentication endpoints.
 * Configurable via environment variables.
 */
@Component
public class AuthRateLimiter {

    private final int loginLimitPerHour;
    private final int registerLimitPerHour;
    private final int forgotPasswordLimitPerHour;
    private final ClientIpHelper clientIpHelper;

    private final Map<String, Deque<Instant>> loginSubmissions = new ConcurrentHashMap<>();
    private final Map<String, Deque<Instant>> registerSubmissions = new ConcurrentHashMap<>();
    private final Map<String, Deque<Instant>> forgotPasswordSubmissions = new ConcurrentHashMap<>();

    public AuthRateLimiter(
            @Value("${app.auth.login.rate-limit-per-hour:15}") int loginLimitPerHour,
            @Value("${app.auth.register.rate-limit-per-hour:10}") int registerLimitPerHour,
            @Value("${app.auth.forgot-password.rate-limit-per-hour:5}") int forgotPasswordLimitPerHour,
            ClientIpHelper clientIpHelper
    ) {
        this.loginLimitPerHour = loginLimitPerHour;
        this.registerLimitPerHour = registerLimitPerHour;
        this.forgotPasswordLimitPerHour = forgotPasswordLimitPerHour;
        this.clientIpHelper = clientIpHelper;
    }

    public synchronized void checkLoginRateLimit(String clientIp) {
        checkLimit(clientIp, loginSubmissions, loginLimitPerHour, "Too many login attempts. Please try again later.");
    }

    public synchronized void checkLoginRateLimit(HttpServletRequest request) {
        checkLoginRateLimit(clientIpHelper.extractClientIp(request));
    }

    public synchronized void checkRegisterRateLimit(String clientIp) {
        checkLimit(clientIp, registerSubmissions, registerLimitPerHour, "Too many registration attempts. Please try again later.");
    }

    public synchronized void checkRegisterRateLimit(HttpServletRequest request) {
        checkRegisterRateLimit(clientIpHelper.extractClientIp(request));
    }

    public synchronized void checkForgotPasswordRateLimit(String clientIp) {
        checkLimit(clientIp, forgotPasswordSubmissions, forgotPasswordLimitPerHour, "Too many password reset requests. Please try again later.");
    }

    public synchronized void checkForgotPasswordRateLimit(HttpServletRequest request) {
        checkForgotPasswordRateLimit(clientIpHelper.extractClientIp(request));
    }

    private void checkLimit(String clientIp, Map<String, Deque<Instant>> map, int limitPerHour, String message) {
        if (clientIp == null || clientIp.isBlank()) {
            clientIp = "unknown";
        }

        Instant now = Instant.now();
        Instant oneHourAgo = now.minus(1, ChronoUnit.HOURS);

        Deque<Instant> timestamps = map.computeIfAbsent(clientIp, k -> new ArrayDeque<>());

        while (!timestamps.isEmpty() && timestamps.peekFirst().isBefore(oneHourAgo)) {
            timestamps.pollFirst();
        }

        if (timestamps.size() >= limitPerHour) {
            Instant oldest = timestamps.peekFirst();
            long retryAfterSeconds = Math.max(1, Duration.between(now, oldest.plus(1, ChronoUnit.HOURS)).getSeconds());
            throw new RateLimitExceededException(retryAfterSeconds, message);
        }

        timestamps.addLast(now);
    }

    public synchronized void reset() {
        loginSubmissions.clear();
        registerSubmissions.clear();
        forgotPasswordSubmissions.clear();
    }
}
