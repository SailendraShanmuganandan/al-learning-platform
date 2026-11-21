package com.allearning.backend.ai.service;

import com.allearning.backend.ai.entity.AiFeature;
import com.allearning.backend.ai.entity.AiUsageLog;
import com.allearning.backend.ai.repository.AiUsageLogRepository;
import com.allearning.backend.communication.exception.RateLimitExceededException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Enforces per-student rolling 24-hour rate limits and minimum intervals (FR-AI-01).
 * <p>
 * SRS Limits:
 * - CHATBOT: 20 calls per rolling 24 hours
 * - MISTAKE_EXPLANATION: 20 calls per rolling 24 hours
 * - STUDY_ADVICE: Minimum interval of 60 minutes between requests
 * - QUESTION_GENERATION: Admin action, not rate-limited for students
 */
@Service
public class AiRateLimitService {

    private final int chatbotPerDay;
    private final int mistakeExplanationPerDay;
    private final int studyAdviceMinIntervalMinutes;
    private final AiUsageLogRepository usageLogRepository;

    public AiRateLimitService(
            @Value("${app.ai.rate-limit.chatbot-per-day:20}") int chatbotPerDay,
            @Value("${app.ai.rate-limit.mistake-explanation-per-day:20}") int mistakeExplanationPerDay,
            @Value("${app.ai.rate-limit.study-advice-min-interval-minutes:60}") int studyAdviceMinIntervalMinutes,
            AiUsageLogRepository usageLogRepository
    ) {
        this.chatbotPerDay = chatbotPerDay;
        this.mistakeExplanationPerDay = mistakeExplanationPerDay;
        this.studyAdviceMinIntervalMinutes = studyAdviceMinIntervalMinutes;
        this.usageLogRepository = usageLogRepository;
    }

    /**
     * Checks if the user is permitted to invoke the given AI feature.
     *
     * @param userId  ID of the student user
     * @param feature AI feature requested
     * @throws RateLimitExceededException if limit or interval is exceeded
     */
    public void checkRateLimit(Long userId, AiFeature feature) {
        if (userId == null) {
            // Anonymous or system calls (e.g. background question generation) are not student-rate-limited
            return;
        }

        if (feature == AiFeature.QUESTION_GENERATION || feature == AiFeature.EXPLANATION_GENERATION) {
            // Admin question/explanation generation is not student rate-limited
            return;
        }

        OffsetDateTime now = OffsetDateTime.now();

        if (feature == AiFeature.STUDY_ADVICE) {
            checkStudyAdviceInterval(userId, now);
            return;
        }

        int limit = switch (feature) {
            case CHATBOT -> chatbotPerDay;
            case MISTAKE_EXPLANATION -> mistakeExplanationPerDay;
            default -> Integer.MAX_VALUE;
        };

        OffsetDateTime windowStart = now.minusHours(24);
        long count = usageLogRepository.countByUserIdAndFeatureAndCreatedAtAfter(userId, feature, windowStart);

        if (count >= limit) {
            // Find when the oldest request in the 24-hour window will expire
            List<AiUsageLog> logs = usageLogRepository
                    .findByUserIdAndFeatureAndCreatedAtAfterOrderByCreatedAtAsc(userId, feature, windowStart);

            long retryAfterSeconds = 3600; // default fallback 1 hour
            if (!logs.isEmpty()) {
                OffsetDateTime oldestInWindow = logs.get(0).getCreatedAt();
                OffsetDateTime resetTime = oldestInWindow.plusHours(24);
                retryAfterSeconds = Math.max(1, Duration.between(now, resetTime).getSeconds());
            }

            long retryMinutes = Math.max(1, (retryAfterSeconds + 59) / 60);
            throw new RateLimitExceededException(
                    retryAfterSeconds,
                    String.format(
                            "Daily rate limit of %d %s requests exceeded. You can try again in %d minutes.",
                            limit,
                            feature.name().toLowerCase().replace('_', ' '),
                            retryMinutes
                    )
            );
        }
    }

    public boolean canGenerateStudyAdvice(Long userId) {
        if (userId == null) {
            return false;
        }
        OffsetDateTime now = OffsetDateTime.now();
        Optional<AiUsageLog> latest = usageLogRepository
                .findFirstByUserIdAndFeatureOrderByCreatedAtDesc(userId, AiFeature.STUDY_ADVICE);
        if (latest.isPresent()) {
            OffsetDateTime nextAllowed = latest.get().getCreatedAt().plusMinutes(studyAdviceMinIntervalMinutes);
            return !now.isBefore(nextAllowed);
        }
        return true;
    }

    private void checkStudyAdviceInterval(Long userId, OffsetDateTime now) {
        Optional<AiUsageLog> latest = usageLogRepository
                .findFirstByUserIdAndFeatureOrderByCreatedAtDesc(userId, AiFeature.STUDY_ADVICE);

        if (latest.isPresent()) {
            OffsetDateTime nextAllowed = latest.get().getCreatedAt().plusMinutes(studyAdviceMinIntervalMinutes);
            if (now.isBefore(nextAllowed)) {
                long retryAfterSeconds = Math.max(1, Duration.between(now, nextAllowed).getSeconds());
                long retryMinutes = Math.max(1, (retryAfterSeconds + 59) / 60);
                throw new RateLimitExceededException(
                        retryAfterSeconds,
                        String.format(
                                "Personalized study advice can only be generated once every %d minutes. Please try again in %d minutes.",
                                studyAdviceMinIntervalMinutes,
                                retryMinutes
                        )
                );
            }
        }
    }

    public Map<String, Object> getConfiguredLimits() {
        return Map.of(
                "chatbotPerDay", chatbotPerDay,
                "mistakeExplanationPerDay", mistakeExplanationPerDay,
                "studyAdviceMinIntervalMinutes", studyAdviceMinIntervalMinutes
        );
    }
}
