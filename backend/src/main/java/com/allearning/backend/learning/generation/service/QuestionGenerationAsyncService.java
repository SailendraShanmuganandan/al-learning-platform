package com.allearning.backend.learning.generation.service;

import com.allearning.backend.ai.config.AiConfig;
import com.allearning.backend.ai.dto.AiCallOptions;
import com.allearning.backend.ai.entity.AiFeature;
import com.allearning.backend.ai.exception.AiUnavailableException;
import com.allearning.backend.ai.service.AiService;
import com.allearning.backend.learning.document.service.ChapterDocumentService;
import com.allearning.backend.learning.entity.*;
import com.allearning.backend.learning.generation.config.QuestionGenerationConfig;
import com.allearning.backend.learning.generation.dto.RawGeneratedQuestion;
import com.allearning.backend.learning.generation.validator.QuestionGenerationValidator;
import com.allearning.backend.learning.generation.validator.QuestionTextNormalizer;
import com.allearning.backend.learning.generation.validator.ValidationResult;
import com.allearning.backend.learning.repository.ChapterTopicRepository;
import com.allearning.backend.learning.repository.QuestionGenerationJobRepository;
import com.allearning.backend.learning.repository.QuestionRepository;
import com.allearning.backend.learning.service.QuizService;
import com.fasterxml.jackson.core.type.TypeReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class QuestionGenerationAsyncService {

    private static final Logger log = LoggerFactory.getLogger(QuestionGenerationAsyncService.class);

    private final QuestionGenerationJobRepository jobRepository;
    private final QuestionRepository questionRepository;
    private final ChapterTopicRepository topicRepository;
    private final ChapterDocumentService documentService;
    private final QuizService quizService;
    private final AiService aiService;
    private final QuestionGenerationValidator validator;
    private final QuestionGenerationConfig config;
    private final AiConfig aiConfig;

    public QuestionGenerationAsyncService(
            QuestionGenerationJobRepository jobRepository,
            QuestionRepository questionRepository,
            ChapterTopicRepository topicRepository,
            ChapterDocumentService documentService,
            QuizService quizService,
            AiService aiService,
            QuestionGenerationValidator validator,
            QuestionGenerationConfig config,
            AiConfig aiConfig
    ) {
        this.jobRepository = jobRepository;
        this.questionRepository = questionRepository;
        this.topicRepository = topicRepository;
        this.documentService = documentService;
        this.quizService = quizService;
        this.aiService = aiService;
        this.validator = validator;
        this.config = config;
        this.aiConfig = aiConfig;
    }

    /**
     * Executes asynchronous question generation on a dedicated executor (FR-GEN-08).
     */
    @Async("questionGenerationExecutor")
    public void processJobAsync(Long jobId) {
        log.info("Starting asynchronous processing for question generation job id={}", jobId);

        // 1. Claim the job: PENDING -> RUNNING with startedAt, in one conditional
        //    UPDATE, so only one worker can ever process a given job.
        if (jobRepository.claimJob(jobId, JobStatus.PENDING, JobStatus.RUNNING, OffsetDateTime.now()) != 1) {
            log.warn("Job id={} not found or no longer PENDING; skipping async processing", jobId);
            return;
        }
        QuestionGenerationJob job = jobRepository.findById(jobId).orElse(null);
        if (job == null) {
            log.warn("Job id={} not found for async processing", jobId);
            return;
        }

        try {
            // 2. Resolve quiz
            Quiz quiz = quizService.getOrCreateDraftQuiz(job.getChapterId());
            Long quizId = quiz.getQuizId();

            // 3. Load document text
            String fullText = documentService.getExtractedText(job.getDocumentId());
            if (fullText == null || fullText.isBlank()) {
                markJobFailed(jobId, "No extracted text found in source document.");
                return;
            }

            String normalizedFullText = QuestionTextNormalizer.normalize(fullText);

            // 4. Split into sections
            List<String> sections = DocumentSectionSplitter.split(
                    fullText,
                    config.getSectionChars(),
                    config.getMaxSections()
            );

            if (sections.isEmpty()) {
                markJobFailed(jobId, "Document content could not be sectioned for processing.");
                return;
            }

            // 5. Pre-load existing chapter questions and topic names
            List<Question> existingQuestions = questionRepository.findAllByChapterId(job.getChapterId());
            Set<String> normalizedExisting = existingQuestions.stream()
                    .map(q -> QuestionTextNormalizer.normalize(q.getQuestionText()))
                    .collect(Collectors.toSet());

            List<String> existingTopicNames = topicRepository.findByChapterIdOrderByNameAsc(job.getChapterId())
                    .stream()
                    .map(ChapterTopic::getName)
                    .toList();

            List<String> promptQuestionsSample = existingQuestions.stream()
                    .sorted((a, b) -> b.getCreatedAt().compareTo(a.getCreatedAt()))
                    .limit(config.getExistingQuestionsLimit())
                    .map(Question::getQuestionText)
                    .toList();

            Set<String> jobAcceptedQuestions = new HashSet<>();
            int requestedTotal = job.getRequestedCount();
            int numSections = sections.size();

            // Calculate base questions per section with slight over-requesting to compensate for rejections
            int basePerSection = Math.max(1, (int) Math.ceil((double) requestedTotal / numSections));
            int overRequestPerSection = Math.min(requestedTotal, (int) Math.ceil(basePerSection * 1.3));

            int currentSaved = 0;

            // 6. Process each section
            for (int sIdx = 0; sIdx < sections.size(); sIdx++) {
                if (currentSaved >= requestedTotal) {
                    break;
                }

                String sectionText = sections.get(sIdx);
                int questionsToRequest = Math.min(
                        overRequestPerSection,
                        (requestedTotal - currentSaved) + 2
                );

                String systemPrompt = buildSystemPrompt(
                        questionsToRequest,
                        config.getOptionsPerQuestion(),
                        job.getLanguage(),
                        existingTopicNames,
                        promptQuestionsSample
                );

                if (!aiConfig.isEnabled()) {
                    log.warn("AI generation was disabled by system administrator while job {} was running", jobId);
                    markJobFailedKeepSaved(jobId, "AI generation was disabled by system administrator");
                    return;
                }

                List<RawGeneratedQuestion> rawBatch;
                try {
                    rawBatch = aiService.callForJson(
                            AiFeature.QUESTION_GENERATION,
                            null, // null for admin/system generation (not student rate-limited)
                            systemPrompt,
                            sectionText,
                            new AiCallOptions(2048, java.time.Duration.ofSeconds(30)),
                            new TypeReference<List<RawGeneratedQuestion>>() {},
                            items -> {
                                if (items == null || items.isEmpty()) {
                                    throw new IllegalArgumentException("Returned questions list cannot be null or empty");
                                }
                            }
                    );
                } catch (AiUnavailableException e) {
                    if ("AI_DISABLED".equals(e.getErrorCode())) {
                        log.warn("AI generation was disabled by system administrator during job {}: {}", jobId, e.getMessage());
                        markJobFailedKeepSaved(jobId, "AI generation was disabled by system administrator");
                        return;
                    }
                    if ("AI_DAILY_CAP_REACHED".equals(e.getErrorCode())) {
                        log.warn("AI daily cap reached during job {}: {}", jobId, e.getMessage());
                        markJobFailedKeepSaved(jobId, e.getMessage());
                        return;
                    }
                    log.warn("AI service unavailable during section {} of job {}: {}", sIdx, jobId, e.getMessage());
                    markJobFailedKeepSaved(jobId, "AI provider became unavailable during generation. Generated " + currentSaved + " questions before failure.");
                    return;
                }

                if (rawBatch == null || rawBatch.isEmpty()) {
                    continue;
                }

                // 7. Validate and commit each question immediately
                for (RawGeneratedQuestion rawQ : rawBatch) {
                    if (currentSaved >= requestedTotal) {
                        break;
                    }

                    ValidationResult vResult = validator.validate(
                            rawQ,
                            normalizedFullText,
                            normalizedExisting,
                            jobAcceptedQuestions
                    );

                    if (!vResult.valid()) {
                        log.debug("Rejected generated question in job {}: {}", jobId, vResult.rejectionReason());
                        recordRejection(jobId);
                        continue;
                    }

                    try {
                        saveValidQuestion(
                                jobId,
                                quizId,
                                job.getChapterId(),
                                vResult.data(),
                                job.getLanguage(),
                                job.getCreatedBy(),
                                job.getDocumentId()
                        );
                        jobAcceptedQuestions.add(QuestionTextNormalizer.normalize(vResult.data().questionText()));
                        currentSaved++;
                    } catch (Exception e) {
                        log.warn("Failed to persist valid question in job {}: {}", jobId, e.getMessage());
                        recordRejection(jobId);
                    }
                }
            }

            // 8. Finalize job status
            finalizeJob(jobId, requestedTotal);

        } catch (Exception e) {
            log.error("Fatal error during processing of question generation job {}", jobId, e);
            markJobFailedKeepSaved(jobId, "Unexpected error during question generation: " + e.getMessage());
        }
    }

    /**
     * Saves one valid question in an isolated transaction (FR-GEN-08).
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void saveValidQuestion(
            Long jobId,
            Long quizId,
            Long chapterId,
            ValidationResult.ValidatedQuestionData qData,
            String language,
            Long adminUserId,
            Long documentId
    ) {
        // Resolve or create topic
        Long topicId = resolveOrCreateTopic(chapterId, qData.rawTopicName());
        if (topicId == null) {
            throw new IllegalArgumentException("No matching or valid topic could be resolved for: " + qData.rawTopicName());
        }

        // Construct Question
        Question q = new Question();
        q.setQuizId(quizId);
        q.setQuestionText(qData.questionText());
        q.setExplanation(qData.explanation());
        q.setTopicId(topicId);
        q.setDifficulty(qData.difficulty());
        q.setLanguage(language);
        q.setStatus(QuestionStatus.PENDING); // BR-35: NEVER auto-approve
        q.setSource(QuestionSource.AI);
        q.setSourceDocumentId(documentId);
        q.setGenerationJobId(jobId);
        q.setSourceExcerpt(qData.verbatimExcerpt());
        q.setCreatedBy(adminUserId);

        // Add Options
        List<String> options = qData.options();
        for (int i = 0; i < options.size(); i++) {
            boolean isCorrect = (i == qData.correctIndex());
            QuestionOption opt = new QuestionOption(options.get(i), i + 1, isCorrect);
            q.addOption(opt);
        }

        questionRepository.save(q);

        // Increment generated count on job
        jobRepository.findById(jobId).ifPresent(j -> {
            j.setGeneratedCount(j.getGeneratedCount() + 1);
            jobRepository.save(j);
        });
    }

    /**
     * Increments the rejected counter on the job in an isolated transaction.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordRejection(Long jobId) {
        jobRepository.findById(jobId).ifPresent(j -> {
            j.setRejectedCount(j.getRejectedCount() + 1);
            jobRepository.save(j);
        });
    }

    private Long resolveOrCreateTopic(Long chapterId, String rawTopicName) {
        if (rawTopicName == null || rawTopicName.isBlank()) {
            return null;
        }
        String trimmed = rawTopicName.trim();

        // 1. Existing case-insensitive match
        Optional<ChapterTopic> existing = topicRepository.findFirstByChapterIdAndNameIgnoreCase(chapterId, trimmed);
        if (existing.isPresent()) {
            return existing.get().getTopicId();
        }

        // 2. Propose new topic if within 2..100 chars
        if (trimmed.length() >= 2 && trimmed.length() <= 100) {
            try {
                ChapterTopic newTopic = new ChapterTopic(chapterId, trimmed);
                newTopic.setStatus(TopicStatus.ACTIVE);
                return topicRepository.save(newTopic).getTopicId();
            } catch (Exception e) {
                // In case of concurrent creation race, reload
                return topicRepository.findFirstByChapterIdAndNameIgnoreCase(chapterId, trimmed)
                        .map(ChapterTopic::getTopicId)
                        .orElse(null);
            }
        }
        return null;
    }

    @Transactional
    public void finalizeJob(Long jobId, int requestedTotal) {
        jobRepository.findById(jobId).ifPresent(job -> {
            int generated = job.getGeneratedCount();
            int rejected = job.getRejectedCount();
            job.setCompletedAt(OffsetDateTime.now());

            if (generated == 0) {
                job.setStatus(JobStatus.FAILED);
                job.setErrorMessage("No valid questions could be generated from the document (" + rejected + " items rejected during validation).");
            } else {
                job.setStatus(JobStatus.DONE);
                if (generated < requestedTotal) {
                    job.setErrorMessage("Generated " + generated + " of " + requestedTotal + " requested questions (" + rejected + " rejected during validation).");
                } else {
                    job.setErrorMessage(null);
                }
            }
            jobRepository.save(job);
            log.info("Finalized question generation job id={} with status={}, generated={}, rejected={}",
                    jobId, job.getStatus(), generated, rejected);
        });
    }

    @Transactional
    public void markJobFailed(Long jobId, String reason) {
        jobRepository.findById(jobId).ifPresent(job -> {
            job.setStatus(JobStatus.FAILED);
            job.setErrorMessage(reason);
            job.setCompletedAt(OffsetDateTime.now());
            jobRepository.save(job);
        });
    }

    @Transactional
    public void markJobFailedKeepSaved(Long jobId, String reason) {
        jobRepository.findById(jobId).ifPresent(job -> {
            job.setStatus(JobStatus.FAILED);
            job.setErrorMessage(reason);
            job.setCompletedAt(OffsetDateTime.now());
            jobRepository.save(job);
        });
    }

    private String buildSystemPrompt(
            int count,
            int optionsCount,
            String language,
            List<String> topics,
            List<String> sampleExistingQuestions
    ) {
        StringBuilder sb = new StringBuilder();
        sb.append("You are an expert exam item writer for the General Certificate of Education Advanced Level (A/L) curriculum.\n");
        sb.append("Your task is to generate high-quality multiple choice assessment questions STRICTLY based on the provided curriculum document text.\n\n");

        sb.append("RULES AND CONSTRAINTS (MANDATORY):\n");
        sb.append("1. Grounding: Every question and answer fact MUST be directly supported by the provided text. Never assume or extrapolate external facts.\n");
        sb.append("2. Verbatim Excerpt: For each question, copy a short sentence (at least 15 characters) VERBATIM from the text into 'excerpt'. Do not rephrase or alter this excerpt.\n");
        sb.append("3. Options Count: Each question must contain EXACTLY ").append(optionsCount).append(" distinct, plausible options in the 'options' array.\n");
        sb.append("4. Exactly One Correct Option: Set 'correctIndex' to the 0-based index (0 to ").append(optionsCount - 1).append(") of the single correct option. Distractors must be plausible but unambiguously incorrect.\n");
        sb.append("5. Language: Generate the question text, options, and explanation in language: ").append(language).append(".\n");
        sb.append("6. Explanation: Explain clearly why the correct option is right and briefly why each other option is wrong. Base the explanation mainly on the provided section text. Use general subject knowledge only to clarify, never to introduce facts that the section does not support or that you are unsure about. Write in the question's language (").append(language).append("), plain text only, at most ").append(config.getExplanationMaxChars()).append(" characters.\n");
        sb.append("7. Difficulty: Assign difficulty 'EASY', 'MEDIUM', or 'HARD' based on cognitive depth.\n");
        sb.append("8. Visual References FORBIDDEN: NEVER create questions that depend on or reference a figure, diagram, table, chart, picture, or image (e.g. do not say 'as shown in diagram', 'figure 1', 'table below').\n");
        sb.append("9. Topic Selection: Choose 'topic' from the following existing chapter topics if one matches:\n");
        if (topics.isEmpty()) {
            sb.append("   (No existing topics yet; propose a concise topic name of 2 to 60 characters).\n");
        } else {
            sb.append("   Existing topics: ").append(String.join(", ", topics)).append("\n");
            sb.append("   If none of these fit, propose a concise new topic name (2 to 60 characters).\n");
        }

        if (!sampleExistingQuestions.isEmpty()) {
            sb.append("10. Do NOT repeat or duplicate existing questions:\n");
            for (int i = 0; i < Math.min(20, sampleExistingQuestions.size()); i++) {
                sb.append("   - ").append(sampleExistingQuestions.get(i)).append("\n");
            }
        }

        sb.append("\nOUTPUT FORMAT:\n");
        sb.append("Return ONLY a valid JSON array of up to ").append(count).append(" objects with this exact structure:\n");
        sb.append("""
        [
          {
            "text": "What is the primary function of...?",
            "options": ["Option A", "Option B", "Option C", "Option D"],
            "correctIndex": 0,
            "explanation": "Brief explanation of why this answer is correct...",
            "topic": "Topic Name",
            "difficulty": "MEDIUM",
            "excerpt": "Verbatim sentence copied directly from text."
          }
        ]
        """);

        return sb.toString();
    }
}
