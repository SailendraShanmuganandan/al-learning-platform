package com.allearning.backend.learning.service;

import com.allearning.backend.academic.entity.Chapter;
import com.allearning.backend.academic.repository.ChapterRepository;
import com.allearning.backend.ai.dto.AiCallOptions;
import com.allearning.backend.ai.entity.AiFeature;
import com.allearning.backend.ai.guard.AiAccessGuard;
import com.allearning.backend.ai.service.AiRateLimitService;
import com.allearning.backend.ai.service.AiService;
import com.allearning.backend.learning.dto.MistakeExplanationAiResponse;
import com.allearning.backend.learning.dto.MistakeExplanationResponse;
import com.allearning.backend.learning.entity.AiExplanationCache;
import com.allearning.backend.learning.entity.ChapterTopic;
import com.allearning.backend.learning.entity.Question;
import com.allearning.backend.learning.entity.QuestionOption;
import com.allearning.backend.learning.entity.Quiz;
import com.allearning.backend.learning.repository.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

@Service
@Transactional
public class MistakeExplanationService {

    private static final Logger log = LoggerFactory.getLogger(MistakeExplanationService.class);

    private final AiAccessGuard aiAccessGuard;
    private final AiRateLimitService aiRateLimitService;
    private final AiService aiService;
    private final AiExplanationCacheRepository aiExplanationCacheRepository;
    private final QuizAnswerRepository quizAnswerRepository;
    private final DiagnosticAssessmentAnswerRepository diagnosticAssessmentAnswerRepository;
    private final QuestionRepository questionRepository;
    private final QuizRepository quizRepository;
    private final QuestionOptionRepository questionOptionRepository;
    private final ChapterTopicRepository chapterTopicRepository;
    private final ChapterRepository chapterRepository;
    private final int maxChars;

    public MistakeExplanationService(
            AiAccessGuard aiAccessGuard,
            AiRateLimitService aiRateLimitService,
            AiService aiService,
            AiExplanationCacheRepository aiExplanationCacheRepository,
            QuizAnswerRepository quizAnswerRepository,
            DiagnosticAssessmentAnswerRepository diagnosticAssessmentAnswerRepository,
            QuestionRepository questionRepository,
            QuizRepository quizRepository,
            QuestionOptionRepository questionOptionRepository,
            ChapterTopicRepository chapterTopicRepository,
            ChapterRepository chapterRepository,
            @Value("${app.ai.mistake-explanation.max-chars:1500}") int maxChars
    ) {
        this.aiAccessGuard = aiAccessGuard;
        this.aiRateLimitService = aiRateLimitService;
        this.aiService = aiService;
        this.aiExplanationCacheRepository = aiExplanationCacheRepository;
        this.quizAnswerRepository = quizAnswerRepository;
        this.diagnosticAssessmentAnswerRepository = diagnosticAssessmentAnswerRepository;
        this.questionRepository = questionRepository;
        this.quizRepository = quizRepository;
        this.questionOptionRepository = questionOptionRepository;
        this.chapterTopicRepository = chapterTopicRepository;
        this.chapterRepository = chapterRepository;
        this.maxChars = maxChars;
    }

    public MistakeExplanationResponse getMistakeExplanation(Long questionId, Long selectedOptionId, Long userId) {
        // 1. Guard: Student must be ACTIVE and email-verified
        aiAccessGuard.checkAccess(userId);

        // 2. Authorization: Verify the student actually answered this question with this option incorrectly in a completed attempt
        boolean isStudentMistake = quizAnswerRepository.hasIncorrectAnswerForUserAndOption(userId, questionId, selectedOptionId)
                || diagnosticAssessmentAnswerRepository.hasIncorrectAnswerForUserAndOption(userId, questionId, selectedOptionId);

        if (!isStudentMistake) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "You can only request an explanation for questions and options you answered incorrectly in a completed attempt."
            );
        }

        // 3. Metadata resolution (Topic & Chapter)
        Question question = questionRepository.findById(questionId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Question not found: " + questionId));

        MistakeExplanationResponse.SimpleTopicInfo topicInfo = null;
        if (question.getTopicId() != null) {
            Optional<ChapterTopic> topicOpt = chapterTopicRepository.findById(question.getTopicId());
            if (topicOpt.isPresent()) {
                topicInfo = new MistakeExplanationResponse.SimpleTopicInfo(topicOpt.get().getTopicId(), topicOpt.get().getName());
            }
        }

        MistakeExplanationResponse.SimpleChapterInfo chapterInfo = null;
        Long chapterId = quizRepository.findById(question.getQuizId()).map(Quiz::getChapterId).orElse(null);
        if (chapterId != null) {
            Optional<Chapter> chapterOpt = chapterRepository.findById(chapterId);
            if (chapterOpt.isPresent()) {
                chapterInfo = new MistakeExplanationResponse.SimpleChapterInfo(chapterOpt.get().getChapterId(), chapterOpt.get().getName());
            }
        }

        // 4. Cache check
        Optional<AiExplanationCache> cachedOpt = aiExplanationCacheRepository
                .findByQuestionIdAndSelectedOptionId(questionId, selectedOptionId);

        if (cachedOpt.isPresent()) {
            return new MistakeExplanationResponse(
                    cachedOpt.get().getExplanationText(),
                    true,
                    topicInfo,
                    chapterInfo,
                    true
            );
        }

        // 5. Rate limiting for non-cached generation
        aiRateLimitService.checkRateLimit(userId, AiFeature.MISTAKE_EXPLANATION);

        // 6. Gather Question and Options context
        List<QuestionOption> options = question.getOptions() != null && !question.getOptions().isEmpty()
                ? question.getOptions()
                : questionOptionRepository.findByQuestionQuestionIdOrderByOptionOrderAsc(questionId);
        QuestionOption chosenOption = options.stream()
                .filter(o -> o.getOptionId().equals(selectedOptionId))
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Selected option does not belong to this question"));

        QuestionOption correctOption = options.stream()
                .filter(QuestionOption::isCorrect)
                .findFirst()
                .orElse(null);

        // 7. Build Prompts
        String systemPrompt = """
            You are an empathetic, encouraging high school A/L tutor.
            The student has answered a multiple choice question incorrectly.
            Explain in clear, simple, educational terms why their chosen option is incorrect and why the correct option is the right answer.
            Do NOT mention any student names, user IDs, or personal identifiers.
            Do NOT include HTML tags, scripts, or markdown links.
            Output MUST be a JSON object with a single key "explanation" containing your response text.
            """;

        StringBuilder untrustedSb = new StringBuilder();
        untrustedSb.append("Question: ").append(question.getQuestionText()).append("\n");
        if (topicInfo != null) {
            untrustedSb.append("Topic: ").append(topicInfo.name()).append("\n");
        }
        if (chapterInfo != null) {
            untrustedSb.append("Chapter: ").append(chapterInfo.name()).append("\n");
        }
        untrustedSb.append("Options:\n");
        for (QuestionOption opt : options) {
            untrustedSb.append("- ").append(opt.getOptionText())
                    .append(opt.isCorrect() ? " (Correct Answer)" : "")
                    .append(opt.getOptionId().equals(selectedOptionId) ? " (Student Selected)" : "")
                    .append("\n");
        }
        untrustedSb.append("Student chose: ").append(chosenOption.getOptionText()).append("\n");
        if (correctOption != null) {
            untrustedSb.append("Correct option: ").append(correctOption.getOptionText()).append("\n");
        }
        if (question.getExplanation() != null && !question.getExplanation().isBlank()) {
            untrustedSb.append("Reference explanation: ").append(question.getExplanation()).append("\n");
        }
        untrustedSb.append("Language: ").append(question.getLanguage() != null ? question.getLanguage() : "EN").append("\n");

        // 8. Call AI
        MistakeExplanationAiResponse aiResponse = aiService.callForJson(
                AiFeature.MISTAKE_EXPLANATION,
                userId,
                systemPrompt,
                untrustedSb.toString(),
                new AiCallOptions(500, Duration.ofSeconds(15)),
                MistakeExplanationAiResponse.class,
                resp -> {
                    if (resp == null || resp.explanation() == null || resp.explanation().isBlank()) {
                        throw new IllegalArgumentException("AI returned an empty mistake explanation.");
                    }
                }
        );

        // 9. Clean & truncate
        String cleanExplanation = aiResponse.explanation()
                .replaceAll("<[^>]*>", "")
                .replaceAll("\\[([^\\]]+)\\]\\([^)]+\\)", "$1")
                .trim();

        if (cleanExplanation.length() > maxChars) {
            cleanExplanation = cleanExplanation.substring(0, maxChars).trim();
        }

        // 10. Cache result (handle concurrent insert safely)
        String lang = question.getLanguage() != null ? question.getLanguage() : "EN";
        AiExplanationCache cacheEntry = new AiExplanationCache(
                questionId,
                selectedOptionId,
                cleanExplanation,
                lang
        );

        try {
            aiExplanationCacheRepository.save(cacheEntry);
        } catch (DataIntegrityViolationException ex) {
            // Race condition: another concurrent thread already cached it
            log.info("Concurrent insert for explanation cache (q={}, opt={}), reading winning entry", questionId, selectedOptionId);
            Optional<AiExplanationCache> raceWinner = aiExplanationCacheRepository
                    .findByQuestionIdAndSelectedOptionId(questionId, selectedOptionId);
            if (raceWinner.isPresent()) {
                cleanExplanation = raceWinner.get().getExplanationText();
            }
        }

        return new MistakeExplanationResponse(
                cleanExplanation,
                false,
                topicInfo,
                chapterInfo,
                true
        );
    }
}
