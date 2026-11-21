package com.allearning.backend.ai.dto;

import java.util.List;
import java.util.Map;

/**
 * Admin response payload summarizing AI usage metrics and limits (FR-AI-01, FR-AI-07).
 * Never exposes API keys.
 */
public record AdminAiUsageResponse(
        String activeProvider,
        Map<String, Object> configuredLimits,
        AiUsageSummaryDto summary,
        List<DailyFeatureUsageDto> dailyUsage,
        long callsToday,
        int dailyCap,
        String dailyCapTimezone
) {}
