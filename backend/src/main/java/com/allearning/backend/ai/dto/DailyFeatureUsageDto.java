package com.allearning.backend.ai.dto;

public record DailyFeatureUsageDto(
        String date,
        String feature,
        long callCount,
        long inputTokens,
        long outputTokens
) {}
