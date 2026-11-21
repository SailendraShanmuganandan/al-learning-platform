package com.allearning.backend.ai.dto;

import java.util.Map;

public record AiUsageSummaryDto(
        long totalCalls,
        long totalInputTokens,
        long totalOutputTokens,
        Map<String, Long> callsByFeature,
        Map<String, Long> inputTokensByFeature,
        Map<String, Long> outputTokensByFeature
) {}
