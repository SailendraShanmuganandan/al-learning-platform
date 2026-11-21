package com.allearning.backend.ai.dto;

/**
 * Public/authenticated status descriptor for AI availability (FR-AI-01).
 * Never exposes URLs, keys, or sensitive configuration details.
 */
public record AiStatusResponse(
        boolean available,
        String provider,
        boolean studentFeaturesEnabled
) {}
