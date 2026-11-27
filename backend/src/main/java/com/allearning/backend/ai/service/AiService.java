package com.allearning.backend.ai.service;

import com.allearning.backend.ai.config.AiConfig;
import com.allearning.backend.ai.dto.AiCallOptions;
import com.allearning.backend.ai.entity.AiFeature;
import com.allearning.backend.ai.entity.AiUsageLog;
import com.allearning.backend.ai.exception.AiUnavailableException;
import com.allearning.backend.ai.guard.AiPiiGuard;
import com.allearning.backend.ai.guard.AiPromptBuilder;
import com.allearning.backend.ai.provider.AiProvider;
import com.allearning.backend.ai.provider.AiProviderResponse;
import com.allearning.backend.ai.repository.AiUsageLogRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.function.Consumer;

/**
 * Primary gateway for all platform features consuming AI capabilities (FR-AI-01).
 * <p>
 * Enforces:
 * 1. SEC-17 prompt injection separation (system instruction distinct, untrusted data delimited).
 * 2. FR-AI-05 PII redaction (email and phone stripping).
 * 3. SEC-19 / SEC-20 / FR-AI-07 audit logging to {@code ai_usage_log} with ZERO content stored.
 * 4. FR-AI-06 graceful degradation via {@link AiUnavailableException}.
 * 5. Structured output validation with single-retry recovery.
 */
@Service
public class AiService {

    private static final Logger log = LoggerFactory.getLogger(AiService.class);

    private final AiProvider aiProvider;
    private final AiConfig aiConfig;
    private final AiPiiGuard piiGuard;
    private final AiPromptBuilder promptBuilder;
    private final AiUsageLogRepository usageLogRepository;
    private final ObjectMapper objectMapper;

    public AiService(
            AiProvider aiProvider,
            AiConfig aiConfig,
            AiPiiGuard piiGuard,
            AiPromptBuilder promptBuilder,
            AiUsageLogRepository usageLogRepository
    ) {
        this.aiProvider = aiProvider;
        this.aiConfig = aiConfig;
        this.piiGuard = piiGuard;
        this.promptBuilder = promptBuilder;
        this.usageLogRepository = usageLogRepository;
        this.objectMapper = new ObjectMapper().findAndRegisterModules();
    }

    /**
     * Executes an AI completion call for a feature.
     *
     * @param feature          target domain feature
     * @param userIdOrNull     user requesting completion (null for system/admin jobs)
     * @param systemPrompt     trusted system instructions
     * @param untrustedContent user data payload to be analyzed
     * @param options          timeout and token overrides (null for defaults)
     * @return generated completion string
     * @throws AiUnavailableException on failure, timeout, or empty response
     */
    public String call(
            AiFeature feature,
            Long userIdOrNull,
            String systemPrompt,
            String untrustedContent,
            AiCallOptions options
    ) {
        if (!aiConfig.isEnabled()) {
            throw new AiUnavailableException("AI features are globally disabled (AI_ENABLED=false).", "AI_DISABLED");
        }

        if (aiConfig.getGlobalDailyCallCap() > 0) {
            long callsToday = countCallsToday();
            if (callsToday >= aiConfig.getGlobalDailyCallCap()) {
                throw new AiUnavailableException(
                        "Daily AI call cap reached. Resets at midnight " + aiConfig.getDailyCapTimezone() + ".",
                        "AI_DAILY_CAP_REACHED"
                );
            }
        }

        Integer inputTokens = null;
        Integer outputTokens = null;

        try {
            // a) PII Guard
            String sanitizedContent = piiGuard.sanitize(untrustedContent);

            // b) Prompt builder with delimiter and security directive
            String secureSystemPrompt = promptBuilder.buildSystemPrompt(systemPrompt);
            String wrappedContent = promptBuilder.wrapUntrustedContent(sanitizedContent);

            // c) Options resolution
            Duration timeout = (options != null && options.timeout() != null)
                    ? options.timeout()
                    : aiConfig.getDefaultTimeout();

            Integer maxTokens = (options != null && options.maxOutputTokens() != null)
                    ? options.maxOutputTokens()
                    : aiConfig.getMaxOutputTokens();

            // d) Call provider
            AiProviderResponse response = aiProvider.generateCompletion(
                    feature,
                    secureSystemPrompt,
                    wrappedContent,
                    maxTokens,
                    timeout
            );

            if (response == null || response.content() == null || response.content().isBlank()) {
                throw new AiUnavailableException("AI provider returned an empty or blank response.");
            }

            inputTokens = response.inputTokens();
            outputTokens = response.outputTokens();

            return response.content();

        } catch (AiUnavailableException e) {
            throw e;
        } catch (Exception e) {
            log.warn("AI call failed for feature {}: {}", feature, e.getMessage());
            throw new AiUnavailableException("AI service is currently unavailable.", e);
        } finally {
            // Always record one row in ai_usage_log for every call (success or failure; tokens null when unknown)
            recordUsage(userIdOrNull, feature, inputTokens, outputTokens);
        }
    }

    /**
     * Helper for structured JSON output.
     * Parses the response into {@code targetType}, runs the caller's validator, retries once on error,
     * and throws {@link AiUnavailableException} if both attempts fail.
     */
    public <T> T callForJson(
            AiFeature feature,
            Long userIdOrNull,
            String systemPrompt,
            String untrustedContent,
            AiCallOptions options,
            Class<T> targetType,
            Consumer<T> validator
    ) {
        // Attempt 1
        try {
            String rawOutput = call(feature, userIdOrNull, systemPrompt, untrustedContent, options);
            T parsed = parseAndValidate(rawOutput, targetType, validator);
            return parsed;
        } catch (AiUnavailableException e) {
            if ("AI_DISABLED".equals(e.getErrorCode()) || "AI_DAILY_CAP_REACHED".equals(e.getErrorCode())) {
                throw e;
            }
            log.warn("Structured AI output attempt 1 failed: {}. Retrying once...", e.getMessage());
        } catch (Exception firstAttemptError) {
            log.warn("Structured AI output attempt 1 failed: {}. Retrying once...", firstAttemptError.getMessage());
        }

        // Attempt 2 (single retry with strict JSON instruction)
        try {
            String retrySystemPrompt = (systemPrompt != null ? systemPrompt : "") +
                    "\nIMPORTANT: Your previous output was invalid. Return ONLY a valid JSON object or array. Do NOT include markdown formatting, backticks, or extra commentary.";

            String rawRetry = call(feature, userIdOrNull, retrySystemPrompt, untrustedContent, options);
            return parseAndValidate(rawRetry, targetType, validator);
        } catch (AiUnavailableException e) {
            throw e;
        } catch (Exception secondAttemptError) {
            log.warn("Structured AI output attempt 2 failed: {}", secondAttemptError.getMessage());
            throw new AiUnavailableException("AI returned invalid structured output after retry.", secondAttemptError);
        }
    }

    /**
     * Helper for structured JSON output with generic {@link TypeReference}.
     */
    public <T> T callForJson(
            AiFeature feature,
            Long userIdOrNull,
            String systemPrompt,
            String untrustedContent,
            AiCallOptions options,
            TypeReference<T> typeRef,
            Consumer<T> validator
    ) {
        try {
            String rawOutput = call(feature, userIdOrNull, systemPrompt, untrustedContent, options);
            return parseAndValidate(rawOutput, typeRef, validator);
        } catch (AiUnavailableException e) {
            if ("AI_DISABLED".equals(e.getErrorCode()) || "AI_DAILY_CAP_REACHED".equals(e.getErrorCode())) {
                throw e;
            }
            log.warn("Structured AI output attempt 1 (TypeReference) failed: {}. Retrying once...", e.getMessage());
        } catch (Exception firstAttemptError) {
            log.warn("Structured AI output attempt 1 (TypeReference) failed: {}. Retrying once...", firstAttemptError.getMessage());
        }

        try {
            String retrySystemPrompt = (systemPrompt != null ? systemPrompt : "") +
                    "\nIMPORTANT: Your previous output was invalid. Return ONLY a valid JSON object or array. Do NOT include markdown formatting, backticks, or extra commentary.";

            String rawRetry = call(feature, userIdOrNull, retrySystemPrompt, untrustedContent, options);
            return parseAndValidate(rawRetry, typeRef, validator);
        } catch (AiUnavailableException e) {
            throw e;
        } catch (Exception secondAttemptError) {
            log.warn("Structured AI output attempt 2 failed: {}", secondAttemptError.getMessage());
            throw new AiUnavailableException("AI returned invalid structured output after retry.", secondAttemptError);
        }
    }

    private <T> T parseAndValidate(String rawOutput, Class<T> targetType, Consumer<T> validator) throws Exception {
        String json = extractJson(rawOutput);
        T parsed = objectMapper.readValue(json, targetType);
        if (validator != null) {
            validator.accept(parsed);
        }
        return parsed;
    }

    private <T> T parseAndValidate(String rawOutput, TypeReference<T> typeRef, Consumer<T> validator) throws Exception {
        String json = extractJson(rawOutput);
        T parsed = objectMapper.readValue(json, typeRef);
        if (validator != null) {
            validator.accept(parsed);
        }
        return parsed;
    }

    /**
     * Strips leading/trailing markdown code fences (```json ... ```) if present.
     */
    private String extractJson(String text) {
        if (text == null) {
            return "";
        }
        String trimmed = text.trim();
        if (trimmed.startsWith("```json")) {
            trimmed = trimmed.substring(7);
        } else if (trimmed.startsWith("```")) {
            trimmed = trimmed.substring(3);
        }
        if (trimmed.endsWith("```")) {
            trimmed = trimmed.substring(0, trimmed.length() - 3);
        }
        return trimmed.trim();
    }

    private void recordUsage(Long userId, AiFeature feature, Integer inTokens, Integer outTokens) {
        try {
            AiUsageLog logEntry = new AiUsageLog(userId, feature, inTokens, outTokens);
            usageLogRepository.save(logEntry);
        } catch (Exception e) {
            log.warn("Failed to write to ai_usage_log: {}", e.getMessage());
        }
    }

    public AiProvider getActiveProvider() {
        return aiProvider;
    }

    public long countCallsToday() {
        try {
            ZoneId zoneId = ZoneId.of(aiConfig.getDailyCapTimezone());
            ZonedDateTime nowInZone = ZonedDateTime.now(zoneId);
            ZonedDateTime startOfDay = nowInZone.toLocalDate().atStartOfDay(zoneId);
            ZonedDateTime endOfDay = startOfDay.plusDays(1).minusNanos(1);
            return usageLogRepository.countByCreatedAtBetween(
                    startOfDay.toOffsetDateTime(),
                    endOfDay.toOffsetDateTime()
            );
        } catch (Exception e) {
            log.warn("Failed to compute calls today: {}", e.getMessage());
            return 0;
        }
    }
}
