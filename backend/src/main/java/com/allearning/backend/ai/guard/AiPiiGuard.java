package com.allearning.backend.ai.guard;

import org.springframework.stereotype.Component;

import java.util.regex.Pattern;

/**
 * PII redaction filter for untrusted user content before sending to an AI provider (FR-AI-05).
 * <p>
 * Defense-in-depth: Strips email addresses and phone numbers by pattern.
 * The calling domain service is still responsible for never including user IDs, full names, or physical addresses.
 */
@Component
public class AiPiiGuard {

    private static final Pattern EMAIL_PATTERN = Pattern.compile(
            "[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}",
            Pattern.CASE_INSENSITIVE
    );

    // Matches standard international and local phone formats (including +94, +1, spaced/dashed groups, parentheses)
    private static final Pattern PHONE_PATTERN = Pattern.compile(
            "(?:\\+?\\d{1,3}[-\\s.]?)?(?:\\(\\d{2,4}\\)|\\d{2,4})[-\\s.]?\\d{3,4}[-\\s.]?\\d{3,4}|\\+?\\d{9,14}"
    );

    public static final String REDACTED_EMAIL = "[EMAIL_REDACTED]";
    public static final String REDACTED_PHONE = "[PHONE_REDACTED]";

    /**
     * Sanitizes untrusted content by redacting email addresses and phone numbers.
     *
     * @param content raw untrusted text
     * @return sanitized text with PII replaced by placeholders
     */
    public String sanitize(String content) {
        if (content == null || content.isBlank()) {
            return content;
        }

        String sanitized = EMAIL_PATTERN.matcher(content).replaceAll(REDACTED_EMAIL);
        sanitized = PHONE_PATTERN.matcher(sanitized).replaceAll(REDACTED_PHONE);
        return sanitized;
    }
}
