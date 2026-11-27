package com.allearning.backend.learning.service;

import com.allearning.backend.ai.dto.AiCallOptions;
import com.allearning.backend.ai.entity.AiFeature;
import com.allearning.backend.ai.guard.AiAccessGuard;
import com.allearning.backend.ai.service.AiRateLimitService;
import com.allearning.backend.ai.service.AiService;
import com.allearning.backend.learning.dto.*;
import com.allearning.backend.learning.service.PerformanceLevel;
import com.allearning.backend.learning.entity.StudentAiAdvice;
import com.allearning.backend.learning.repository.StudentAiAdviceRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.*;

@Service
@Transactional
public class StudyAdviceService {

    private static final Logger log = LoggerFactory.getLogger(StudyAdviceService.class);

    private final AiAccessGuard aiAccessGuard;
    private final AiRateLimitService aiRateLimitService;
    private final AiService aiService;
    private final AnalyticsService analyticsService;
    private final MistakeService mistakeService;
    private final RecommendationService recommendationService;
    private final StudentAiAdviceRepository studentAiAdviceRepository;
    private final ObjectMapper objectMapper;

    public StudyAdviceService(
            AiAccessGuard aiAccessGuard,
            AiRateLimitService aiRateLimitService,
            AiService aiService,
            AnalyticsService analyticsService,
            MistakeService mistakeService,
            RecommendationService recommendationService,
            StudentAiAdviceRepository studentAiAdviceRepository
    ) {
        this.aiAccessGuard = aiAccessGuard;
        this.aiRateLimitService = aiRateLimitService;
        this.aiService = aiService;
        this.analyticsService = analyticsService;
        this.mistakeService = mistakeService;
        this.recommendationService = recommendationService;
        this.studentAiAdviceRepository = studentAiAdviceRepository;
        this.objectMapper = new ObjectMapper()
                .findAndRegisterModules()
                .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    }

    /**
     * Generates study advice if the student meets eligibility criteria and interval limits.
     * Skips silently if not eligible. Never throws unhandled exceptions out to the caller.
     */
    public void generateAdviceIfEligible(Long userId) {
        if (userId == null) {
            return;
        }

        try {
            // 1. Eligibility: student account is ACTIVE and email verified
            if (!aiAccessGuard.isEligible(userId)) {
                log.debug("User {} is not eligible for AI study advice (inactive or unverified).", userId);
                return;
            }

            // 2. Eligibility: student has at least one chapter with a calculated performance level (not INSUFFICIENT_DATA)
            List<ChapterPerformanceDto> chapterPerfs = analyticsService.getChapterPerformances(userId, null);
            boolean hasCalculatedLevel = chapterPerfs.stream()
                    .anyMatch(p -> p.level() != null && p.level() != PerformanceLevel.INSUFFICIENT_DATA);

            if (!hasCalculatedLevel) {
                log.debug("User {} has no calculated chapter performance level; skipping study advice.", userId);
                return;
            }

            // 3. Rate limit check: at most 1 generation per 60 minutes
            if (!aiRateLimitService.canGenerateStudyAdvice(userId)) {
                log.debug("User {} generated study advice recently; skipping to avoid churn.", userId);
                return;
            }

            // 4. Gather candidates from RecommendationService (reuse rule-based logic)
            List<RecommendationCandidate> adviceCandidates = recommendationService.getAdviceCandidates(userId);
            List<StudyAdviceResponse.StudyAdviceItem> candidateItems = new ArrayList<>();
            int cIdx = 0;
            for (RecommendationCandidate c : adviceCandidates) {
                candidateItems.add(new StudyAdviceResponse.StudyAdviceItem(
                        toKey(c.target(), cIdx++),
                        c.type(),
                        c.title(),
                        c.reasonCode(),
                        c.target()
                ));
            }

            if (candidateItems.isEmpty()) {
                Recommendation rec = recommendationService.getNextRecommendation(userId);
                candidateItems = buildCandidatesList(rec);
            }

            if (candidateItems.isEmpty()) {
                return;
            }

            // Map candidate keys to items
            Map<String, StudyAdviceResponse.StudyAdviceItem> candidatesByKey = new LinkedHashMap<>();
            for (StudyAdviceResponse.StudyAdviceItem item : candidateItems) {
                candidatesByKey.put(item.key(), item);
            }

            // 5. Build Aggregated Summary (NO student identifiers, NO raw attempt rows)
            MistakeSummaryResponse mistakeSummary = mistakeService.getMistakesSummary(userId);
            long activeMistakes = mistakeSummary != null ? mistakeSummary.totalActive() : 0;

            StringBuilder untrustedContext = new StringBuilder();
            untrustedContext.append("Chapter Performance Summary:\n");
            for (ChapterPerformanceDto p : chapterPerfs) {
                if (p.level() != PerformanceLevel.INSUFFICIENT_DATA) {
                    untrustedContext.append("- Chapter: ").append(p.chapterName())
                            .append(", Level: ").append(p.level())
                            .append(", Accuracy: ").append(p.accuracy() != null ? Math.round(p.accuracy() * 100) + "%" : "N/A")
                            .append(", Trend: ").append(p.trend() != null ? p.trend() : "STEADY")
                            .append("\n");
                }
            }
            untrustedContext.append("Active Unmastered Mistakes: ").append(activeMistakes).append("\n\n");

            untrustedContext.append("Recommended Candidate Items:\n");
            for (StudyAdviceResponse.StudyAdviceItem item : candidateItems) {
                untrustedContext.append("- Key: ").append(item.key())
                        .append(", Title: ").append(item.title())
                        .append(", Reason: ").append(item.reason())
                        .append("\n");
            }

            // 6. System Prompt
            String systemPrompt = """
                You are an empathetic, encouraging high school A/L tutor.
                Review the aggregated performance data and select 1 to 3 items from the candidate list that will best help the student progress.
                Do NOT mention student names, user IDs, or personal identifiers.
                Do NOT change student levels, assign marks, or predict exam scores.
                Do NOT hallucinate or invent new candidate keys; only choose from the candidate keys provided in the list.
                Return a JSON object with:
                - "advice": empathetic, actionable advice (1-2 paragraphs) in plain text or light markdown.
                - "recommendedItemKeys": array of 1 to 3 keys chosen strictly from the candidates list.
                """;

            // 7. Call AI
            StudyAdviceAiResponse aiResponse = aiService.callForJson(
                    AiFeature.STUDY_ADVICE,
                    userId,
                    systemPrompt,
                    untrustedContext.toString(),
                    new AiCallOptions(600, Duration.ofSeconds(20)),
                    StudyAdviceAiResponse.class,
                    resp -> {
                        if (resp == null || resp.advice() == null || resp.advice().isBlank()) {
                            throw new IllegalArgumentException("AI returned empty study advice.");
                        }
                    }
            );

            // 8. Validate advice & candidate keys
            String adviceText = aiResponse.advice()
                    .replaceAll("<[^>]*>", "")
                    .trim();
            if (adviceText.length() > 2000) {
                adviceText = adviceText.substring(0, 2000).trim();
            }

            List<StudyAdviceResponse.StudyAdviceItem> validatedItems = new ArrayList<>();
            if (aiResponse.recommendedItemKeys() != null) {
                for (String key : aiResponse.recommendedItemKeys()) {
                    if (key != null && candidatesByKey.containsKey(key.trim())) {
                        StudyAdviceResponse.StudyAdviceItem match = candidatesByKey.get(key.trim());
                        if (!validatedItems.contains(match)) {
                            validatedItems.add(match);
                        }
                        if (validatedItems.size() >= 3) {
                            break;
                        }
                    }
                }
            }

            // Fallback: If 0 valid keys remain, fall back to top rule-based candidate
            if (validatedItems.isEmpty() && !candidateItems.isEmpty()) {
                validatedItems.add(candidateItems.get(0));
            }

            String itemsJson = objectMapper.writeValueAsString(validatedItems);

            // 9. Upsert into student_ai_advice
            Optional<StudentAiAdvice> existingOpt = studentAiAdviceRepository.findByStudentId(userId);
            StudentAiAdvice adviceEntity = existingOpt.isPresent()
                    ? existingOpt.get()
                    : new StudentAiAdvice(userId, adviceText, itemsJson, OffsetDateTime.now());
            adviceEntity.setAdviceText(adviceText);
            adviceEntity.setRecommendedItems(itemsJson);
            adviceEntity.setGeneratedAt(OffsetDateTime.now());

            studentAiAdviceRepository.save(adviceEntity);
            log.info("Successfully generated AI study advice for student {}", userId);

        } catch (Exception e) {
            log.warn("Study advice generation failed or was skipped for student {}: {}", userId, e.getMessage());
        }
    }

    @Transactional(readOnly = true)
    public Optional<StudyAdviceResponse> getLatestAdvice(Long userId) {
        if (userId == null) {
            return Optional.empty();
        }

        return studentAiAdviceRepository.findByStudentId(userId).map(entity -> {
            List<StudyAdviceResponse.StudyAdviceItem> items = new ArrayList<>();
            try {
                if (entity.getRecommendedItems() != null && !entity.getRecommendedItems().isBlank()) {
                    String raw = entity.getRecommendedItems().trim();
                    if (raw.startsWith("\"") && raw.endsWith("\"")) {
                        try {
                            raw = objectMapper.readValue(raw, String.class);
                        } catch (Exception ignored) {}
                    }
                    items = objectMapper.readValue(
                            raw,
                            new TypeReference<List<StudyAdviceResponse.StudyAdviceItem>>() {}
                    );
                }
            } catch (Exception e) {
                log.warn("Failed to parse recommended_items JSON for student {}: {}", userId, e.getMessage());
            }

            return new StudyAdviceResponse(
                    entity.getAdviceText(),
                    items,
                    entity.getGeneratedAt()
            );
        });
    }

    private List<StudyAdviceResponse.StudyAdviceItem> buildCandidatesList(Recommendation rec) {
        List<StudyAdviceResponse.StudyAdviceItem> items = new ArrayList<>();
        if (rec == null) {
            return items;
        }

        // Main recommendation
        items.add(new StudyAdviceResponse.StudyAdviceItem(
                toKey(rec.target(), 0),
                rec.type(),
                rec.title(),
                rec.reason(),
                rec.target()
        ));

        // Alternatives
        if (rec.alternatives() != null) {
            int idx = 1;
            for (RecommendationAlternative alt : rec.alternatives()) {
                items.add(new StudyAdviceResponse.StudyAdviceItem(
                        toKey(alt.target(), idx++),
                        alt.type(),
                        alt.title(),
                        alt.reason(),
                        alt.target()
                ));
            }
        }

        return items;
    }

    private String toKey(RecommendationTarget t, int index) {
        if (t == null) return "ITEM_" + (index + 1);
        if ("MISTAKES".equalsIgnoreCase(t.kind())) return "MISTAKE_PRACTICE";
        if ("OVERALL_QUIZ".equalsIgnoreCase(t.kind())) return "OVERALL_QUIZ";
        if ("INITIAL_DIAGNOSTIC".equalsIgnoreCase(t.kind())) return "INITIAL_DIAGNOSTIC";
        if (t.quizId() != null) return "QUIZ_" + t.quizId();
        if (t.productId() != null) return "PRODUCT_" + t.productId();
        if (t.chapterId() != null) return "CHAPTER_" + t.chapterId();
        return "ITEM_" + (index + 1);
    }
}
