package com.allearning.backend.ai;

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
import com.allearning.backend.ai.service.AiService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AiServiceTest {

    private AiProvider aiProvider;
    private AiConfig aiConfig;
    private AiPiiGuard piiGuard;
    private AiPromptBuilder promptBuilder;
    private AiUsageLogRepository usageLogRepository;
    private AiService aiService;

    @BeforeEach
    void setUp() {
        aiProvider = mock(AiProvider.class);
        aiConfig = mock(AiConfig.class);
        piiGuard = new AiPiiGuard();
        promptBuilder = new AiPromptBuilder();
        usageLogRepository = mock(AiUsageLogRepository.class);

        when(aiConfig.isEnabled()).thenReturn(true);
        when(aiConfig.getGlobalDailyCallCap()).thenReturn(0);
        when(aiConfig.getMinIntervalMs()).thenReturn(0L);
        when(aiConfig.getDefaultTimeout()).thenReturn(Duration.ofSeconds(30));
        when(aiConfig.getMaxOutputTokens()).thenReturn(1000);

        aiService = new AiService(aiProvider, aiConfig, piiGuard, promptBuilder, usageLogRepository);
    }

    @Test
    @DisplayName("Successful AI call records an ai_usage_log row with tokens and NO content stored")
    void shouldRecordUsageLogOnSuccess() {
        when(aiProvider.generateCompletion(any(), any(), any(), any(), any()))
                .thenReturn(new AiProviderResponse("Generated study plan", 150, 45));

        String result = aiService.call(AiFeature.STUDY_ADVICE, 12L, "System instructions", "Student context", AiCallOptions.defaults());

        assertEquals("Generated study plan", result);

        ArgumentCaptor<AiUsageLog> logCaptor = ArgumentCaptor.forClass(AiUsageLog.class);
        verify(usageLogRepository, times(1)).save(logCaptor.capture());

        AiUsageLog saved = logCaptor.getValue();
        assertEquals(12L, saved.getUserId());
        assertEquals(AiFeature.STUDY_ADVICE, saved.getFeature());
        assertEquals(150, saved.getInputTokens());
        assertEquals(45, saved.getOutputTokens());

        // Verify entity contains zero prompt or response text
        assertEquals(AiUsageLog.class.getDeclaredFields().length, 6); // logId, userId, feature, inputTokens, outputTokens, createdAt
    }

    @Test
    @DisplayName("Failed AI call throws AiUnavailableException and STILL records an ai_usage_log row with null tokens")
    void shouldRecordUsageLogOnFailure() {
        when(aiProvider.generateCompletion(any(), any(), any(), any(), any()))
                .thenThrow(new AiUnavailableException("Provider connection timed out"));

        AiUnavailableException ex = assertThrows(AiUnavailableException.class, () ->
                aiService.call(AiFeature.CHATBOT, 42L, "Prompt", "User query", AiCallOptions.defaults())
        );

        assertEquals("AI_UNAVAILABLE", ex.getErrorCode());

        ArgumentCaptor<AiUsageLog> logCaptor = ArgumentCaptor.forClass(AiUsageLog.class);
        verify(usageLogRepository, times(1)).save(logCaptor.capture());

        AiUsageLog saved = logCaptor.getValue();
        assertEquals(42L, saved.getUserId());
        assertEquals(AiFeature.CHATBOT, saved.getFeature());
        assertNull(saved.getInputTokens());
        assertNull(saved.getOutputTokens());
    }

    public record TestQuestion(String question, int score) {}

    @Test
    @DisplayName("callForJson: valid JSON output parses and passes validation")
    void shouldParseValidJson() {
        when(aiProvider.generateCompletion(any(), any(), any(), any(), any()))
                .thenReturn(new AiProviderResponse("{\"question\": \"What is RAM?\", \"score\": 5}", 50, 20));

        TestQuestion q = aiService.callForJson(
                AiFeature.QUESTION_GENERATION,
                null,
                "Generate question",
                "Context",
                AiCallOptions.defaults(),
                TestQuestion.class,
                item -> {
                    if (item.score() <= 0) throw new IllegalArgumentException("Score must be positive");
                }
        );

        assertNotNull(q);
        assertEquals("What is RAM?", q.question());
        assertEquals(5, q.score());
    }

    @Test
    @DisplayName("callForJson: invalid JSON on first attempt retries once and succeeds if second attempt is valid")
    void shouldRetryOnceOnInvalidJson() {
        when(aiProvider.generateCompletion(any(), any(), any(), any(), any()))
                .thenReturn(new AiProviderResponse("Here is your question: not json", 30, 10))
                .thenReturn(new AiProviderResponse("{\"question\": \"What is ROM?\", \"score\": 10}", 40, 15));

        TestQuestion q = aiService.callForJson(
                AiFeature.QUESTION_GENERATION,
                null,
                "Generate question",
                "Context",
                AiCallOptions.defaults(),
                TestQuestion.class,
                null
        );

        assertNotNull(q);
        assertEquals("What is ROM?", q.question());
        assertEquals(10, q.score());

        // Called provider twice
        verify(aiProvider, times(2)).generateCompletion(any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("callForJson: invalid JSON on both attempts throws AiUnavailableException")
    void shouldFailAfterSingleRetry() {
        when(aiProvider.generateCompletion(any(), any(), any(), any(), any()))
                .thenReturn(new AiProviderResponse("invalid json 1", 20, 5))
                .thenReturn(new AiProviderResponse("invalid json 2", 20, 5));

        AiUnavailableException ex = assertThrows(AiUnavailableException.class, () ->
                aiService.callForJson(
                        AiFeature.QUESTION_GENERATION,
                        null,
                        "Generate question",
                        "Context",
                        AiCallOptions.defaults(),
                        TestQuestion.class,
                        null
                )
        );

        assertEquals("AI_UNAVAILABLE", ex.getErrorCode());
        verify(aiProvider, times(2)).generateCompletion(any(), any(), any(), any(), any());
    }
}
