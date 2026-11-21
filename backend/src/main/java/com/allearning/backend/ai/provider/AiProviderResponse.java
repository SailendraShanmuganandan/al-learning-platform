package com.allearning.backend.ai.provider;

/**
 * Result returned by an {@link AiProvider} implementation.
 *
 * @param content      Generated textual completion
 * @param inputTokens  Input/prompt token count (null if unavailable from provider)
 * @param outputTokens Completion token count (null if unavailable from provider)
 */
public record AiProviderResponse(
        String content,
        Integer inputTokens,
        Integer outputTokens
) {}
