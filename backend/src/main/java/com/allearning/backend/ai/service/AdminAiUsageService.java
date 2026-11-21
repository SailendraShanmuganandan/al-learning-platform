package com.allearning.backend.ai.service;

import com.allearning.backend.ai.config.AiConfig;
import com.allearning.backend.ai.dto.AdminAiUsageResponse;
import com.allearning.backend.ai.dto.AiUsageSummaryDto;
import com.allearning.backend.ai.dto.DailyFeatureUsageDto;
import com.allearning.backend.ai.entity.AiFeature;
import com.allearning.backend.ai.entity.AiUsageLog;
import com.allearning.backend.ai.repository.AiUsageLogRepository;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.*;

@Service
public class AdminAiUsageService {

    private final AiUsageLogRepository usageLogRepository;
    private final AiService aiService;
    private final AiRateLimitService rateLimitService;
    private final AiConfig aiConfig;

    public AdminAiUsageService(
            AiUsageLogRepository usageLogRepository,
            AiService aiService,
            AiRateLimitService rateLimitService,
            AiConfig aiConfig
    ) {
        this.usageLogRepository = usageLogRepository;
        this.aiService = aiService;
        this.rateLimitService = rateLimitService;
        this.aiConfig = aiConfig;
    }

    public AdminAiUsageResponse getUsageReport(LocalDate fromDate, LocalDate toDate) {
        LocalDate to = toDate != null ? toDate : LocalDate.now(ZoneOffset.UTC);
        LocalDate from = fromDate != null ? fromDate : to.minusDays(30);

        if (from.isAfter(to)) {
            LocalDate tmp = from;
            from = to;
            to = tmp;
        }

        OffsetDateTime fromDateTime = from.atStartOfDay().atOffset(ZoneOffset.UTC);
        OffsetDateTime toDateTime = to.atTime(LocalTime.MAX).atOffset(ZoneOffset.UTC);

        List<AiUsageLog> logs = usageLogRepository.findByCreatedAtBetweenOrderByCreatedAtAsc(fromDateTime, toDateTime);

        long totalCalls = logs.size();
        long totalInputTokens = 0;
        long totalOutputTokens = 0;

        Map<String, Long> callsByFeature = new HashMap<>();
        Map<String, Long> inputTokensByFeature = new HashMap<>();
        Map<String, Long> outputTokensByFeature = new HashMap<>();

        // Initialize features with 0
        for (AiFeature f : AiFeature.values()) {
            callsByFeature.put(f.name(), 0L);
            inputTokensByFeature.put(f.name(), 0L);
            outputTokensByFeature.put(f.name(), 0L);
        }

        // Daily accumulator key: date#feature -> stats
        Map<String, long[]> dailyMap = new TreeMap<>(); // sorted by date

        for (AiUsageLog log : logs) {
            String featureName = log.getFeature().name();
            long inTokens = log.getInputTokens() != null ? log.getInputTokens() : 0L;
            long outTokens = log.getOutputTokens() != null ? log.getOutputTokens() : 0L;

            totalInputTokens += inTokens;
            totalOutputTokens += outTokens;

            callsByFeature.put(featureName, callsByFeature.getOrDefault(featureName, 0L) + 1);
            inputTokensByFeature.put(featureName, inputTokensByFeature.getOrDefault(featureName, 0L) + inTokens);
            outputTokensByFeature.put(featureName, outputTokensByFeature.getOrDefault(featureName, 0L) + outTokens);

            String dateStr = log.getCreatedAt().toLocalDate().toString();
            String key = dateStr + "#" + featureName;

            long[] stats = dailyMap.computeIfAbsent(key, k -> new long[3]); // [count, in, out]
            stats[0] += 1;
            stats[1] += inTokens;
            stats[2] += outTokens;
        }

        List<DailyFeatureUsageDto> dailyUsage = new ArrayList<>();
        for (Map.Entry<String, long[]> entry : dailyMap.entrySet()) {
            String[] parts = entry.getKey().split("#");
            String date = parts[0];
            String feature = parts[1];
            long[] stats = entry.getValue();
            dailyUsage.add(new DailyFeatureUsageDto(date, feature, stats[0], stats[1], stats[2]));
        }

        AiUsageSummaryDto summary = new AiUsageSummaryDto(
                totalCalls,
                totalInputTokens,
                totalOutputTokens,
                callsByFeature,
                inputTokensByFeature,
                outputTokensByFeature
        );

        String activeProvider = aiService.getActiveProvider().getProviderName();
        Map<String, Object> configuredLimits = rateLimitService.getConfiguredLimits();
        long callsToday = aiService.countCallsToday();
        int dailyCap = aiConfig.getGlobalDailyCallCap();
        String dailyCapTimezone = aiConfig.getDailyCapTimezone();

        return new AdminAiUsageResponse(
                activeProvider,
                configuredLimits,
                summary,
                dailyUsage,
                callsToday,
                dailyCap,
                dailyCapTimezone
        );
    }
}
