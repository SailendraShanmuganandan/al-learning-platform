package com.allearning.backend.ai.dto;

import java.time.Duration;

/**
 * Optional invocation overrides when calling {@link com.allearning.backend.ai.service.AiService}.
 */
public record AiCallOptions(
        Integer maxOutputTokens,
        Duration timeout
) {
    public static AiCallOptions defaults() {
        return new AiCallOptions(null, null);
    }

    public static AiCallOptions withMaxTokens(int maxTokens) {
        return new AiCallOptions(maxTokens, null);
    }

    public static AiCallOptions withTimeout(Duration timeout) {
        return new AiCallOptions(null, timeout);
    }
}
