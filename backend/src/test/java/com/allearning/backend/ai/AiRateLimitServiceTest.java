package com.allearning.backend.ai;

import com.allearning.backend.ai.entity.AiFeature;
import com.allearning.backend.ai.entity.AiUsageLog;
import com.allearning.backend.ai.repository.AiUsageLogRepository;
import com.allearning.backend.ai.service.AiRateLimitService;
import com.allearning.backend.communication.exception.RateLimitExceededException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AiRateLimitServiceTest {

    private AiUsageLogRepository repository;
    private AiRateLimitService rateLimitService;

    @BeforeEach
    void setUp() {
        repository = mock(AiUsageLogRepository.class);
        // Limits: chatbot 20/day, mistake explanation 20/day, advice 60m interval
        rateLimitService = new AiRateLimitService(20, 20, 60, repository);
    }

    @Test
    @DisplayName("Allows requests up to limit; 21st request throws RateLimitExceededException (HTTP 429)")
    void shouldEnforceDailyLimit() {
        Long userId = 10L;

        // 19 calls -> allowed
        when(repository.countByUserIdAndFeatureAndCreatedAtAfter(eq(userId), eq(AiFeature.CHATBOT), any()))
                .thenReturn(19L);
        assertDoesNotThrow(() -> rateLimitService.checkRateLimit(userId, AiFeature.CHATBOT));

        // 20 calls -> limit reached -> throws RateLimitExceededException
        when(repository.countByUserIdAndFeatureAndCreatedAtAfter(eq(userId), eq(AiFeature.CHATBOT), any()))
                .thenReturn(20L);

        AiUsageLog oldestLog = new AiUsageLog(userId, AiFeature.CHATBOT, 10, 10);
        oldestLog.setCreatedAt(OffsetDateTime.now().minusHours(23)); // 1 hour left
        when(repository.findByUserIdAndFeatureAndCreatedAtAfterOrderByCreatedAtAsc(eq(userId), eq(AiFeature.CHATBOT), any()))
                .thenReturn(List.of(oldestLog));

        RateLimitExceededException ex = assertThrows(RateLimitExceededException.class, () ->
                rateLimitService.checkRateLimit(userId, AiFeature.CHATBOT)
        );

        assertTrue(ex.getRetryAfterSeconds() > 0);
        assertTrue(ex.getMessage().contains("Daily rate limit of 20 chatbot requests exceeded"));
    }

    @Test
    @DisplayName("Rolling window releases older calls once 24 hours have elapsed")
    void shouldReleaseOldCallsInRollingWindow() {
        Long userId = 10L;

        // In the rolling 24-hour window, only 5 calls were made (15 calls were > 24 hours ago)
        when(repository.countByUserIdAndFeatureAndCreatedAtAfter(eq(userId), eq(AiFeature.CHATBOT), any()))
                .thenReturn(5L);

        assertDoesNotThrow(() -> rateLimitService.checkRateLimit(userId, AiFeature.CHATBOT));
    }

    @Test
    @DisplayName("Study advice requires a minimum interval of 60 minutes between calls")
    void shouldEnforceStudyAdviceInterval() {
        Long userId = 10L;

        // Latest advice generated 15 minutes ago -> blocked
        AiUsageLog recentLog = new AiUsageLog(userId, AiFeature.STUDY_ADVICE, 50, 50);
        recentLog.setCreatedAt(OffsetDateTime.now().minusMinutes(15));
        when(repository.findFirstByUserIdAndFeatureOrderByCreatedAtDesc(eq(userId), eq(AiFeature.STUDY_ADVICE)))
                .thenReturn(Optional.of(recentLog));

        RateLimitExceededException ex = assertThrows(RateLimitExceededException.class, () ->
                rateLimitService.checkRateLimit(userId, AiFeature.STUDY_ADVICE)
        );

        assertTrue(ex.getRetryAfterSeconds() > 0);
        assertTrue(ex.getMessage().contains("once every 60 minutes"));

        // Latest advice generated 65 minutes ago -> allowed
        AiUsageLog oldLog = new AiUsageLog(userId, AiFeature.STUDY_ADVICE, 50, 50);
        oldLog.setCreatedAt(OffsetDateTime.now().minusMinutes(65));
        when(repository.findFirstByUserIdAndFeatureOrderByCreatedAtDesc(eq(userId), eq(AiFeature.STUDY_ADVICE)))
                .thenReturn(Optional.of(oldLog));

        assertDoesNotThrow(() -> rateLimitService.checkRateLimit(userId, AiFeature.STUDY_ADVICE));
    }

    @Test
    @DisplayName("Limits are strictly isolated per student user")
    void shouldIsolateLimitsPerUser() {
        Long student1 = 1L;
        Long student2 = 2L;

        // student1 has 20 calls (exhausted)
        when(repository.countByUserIdAndFeatureAndCreatedAtAfter(eq(student1), eq(AiFeature.MISTAKE_EXPLANATION), any()))
                .thenReturn(20L);
        // student2 has 0 calls (free)
        when(repository.countByUserIdAndFeatureAndCreatedAtAfter(eq(student2), eq(AiFeature.MISTAKE_EXPLANATION), any()))
                .thenReturn(0L);

        assertThrows(RateLimitExceededException.class, () ->
                rateLimitService.checkRateLimit(student1, AiFeature.MISTAKE_EXPLANATION)
        );
        assertDoesNotThrow(() ->
                rateLimitService.checkRateLimit(student2, AiFeature.MISTAKE_EXPLANATION)
        );
    }

    @Test
    @DisplayName("QUESTION_GENERATION (admin feature) is never rate-limited by student rate limits")
    void shouldNotRateLimitQuestionGeneration() {
        Long adminId = 99L;
        assertDoesNotThrow(() -> rateLimitService.checkRateLimit(adminId, AiFeature.QUESTION_GENERATION));
        verify(repository, never()).countByUserIdAndFeatureAndCreatedAtAfter(any(), any(), any());
    }
}
