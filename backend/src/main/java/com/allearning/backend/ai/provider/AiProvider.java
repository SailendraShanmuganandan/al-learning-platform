package com.allearning.backend.ai.provider;

import com.allearning.backend.ai.entity.AiFeature;
import com.allearning.backend.ai.exception.AiUnavailableException;

import java.time.Duration;

/**
 * Common abstraction for AI completion providers (FR-AI-01).
 * Implementations may be a deterministic mock or an external API provider.
 */
public interface AiProvider {

    /**
     * Generates a text completion for the specified feature.
     *
     * @param feature              the requesting feature
     * @param systemPrompt         trusted instructions
     * @param untrustedUserContent user payload, delimited and sanitized
     * @param maxOutputTokens      maximum completion tokens (nullable)
     * @param timeout              maximum duration allowed
     * @return completion text and token counts
     * @throws AiUnavailableException on timeout, network failure, or model error
     */
    AiProviderResponse generateCompletion(
            AiFeature feature,
            String systemPrompt,
            String untrustedUserContent,
            Integer maxOutputTokens,
            Duration timeout
    ) throws AiUnavailableException;

    /**
     * @return true if the provider is healthy and configured to accept requests
     */
    boolean isAvailable();

    /**
     * @return provider identifier string (e.g. "mock" or "openai-compatible")
     */
    String getProviderName();
}
