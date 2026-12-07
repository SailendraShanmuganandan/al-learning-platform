package com.allearning.backend.learning.generation.service;

import com.allearning.backend.academic.repository.ChapterRepository;
import com.allearning.backend.ai.config.AiConfig;
import com.allearning.backend.ai.exception.AiUnavailableException;
import com.allearning.backend.learning.document.dto.ChapterDocumentResponse;
import com.allearning.backend.learning.document.service.ChapterDocumentService;
import com.allearning.backend.learning.entity.ChapterDocument;
import com.allearning.backend.learning.entity.DocumentStatus;
import com.allearning.backend.learning.entity.ExtractionStatus;
import com.allearning.backend.learning.entity.JobStatus;
import com.allearning.backend.learning.entity.QuestionGenerationJob;
import com.allearning.backend.learning.generation.config.QuestionGenerationConfig;
import com.allearning.backend.learning.generation.dto.JobStartRequest;
import com.allearning.backend.learning.generation.dto.QuestionGenerationJobResponse;
import com.allearning.backend.learning.repository.ChapterDocumentRepository;
import com.allearning.backend.learning.repository.QuestionGenerationJobRepository;
import com.allearning.backend.learning.service.QuizService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class QuestionGenerationJobService {

    private static final Logger log = LoggerFactory.getLogger(QuestionGenerationJobService.class);

    private final QuestionGenerationJobRepository jobRepository;
    private final ChapterDocumentRepository documentRepository;
    private final ChapterRepository chapterRepository;
    private final ChapterDocumentService documentService;
    private final QuizService quizService;
    private final QuestionGenerationAsyncService asyncService;
    private final QuestionGenerationConfig config;
    private final AiConfig aiConfig;

    public QuestionGenerationJobService(
            QuestionGenerationJobRepository jobRepository,
            ChapterDocumentRepository documentRepository,
            ChapterRepository chapterRepository,
            ChapterDocumentService documentService,
            QuizService quizService,
            QuestionGenerationAsyncService asyncService,
            QuestionGenerationConfig config,
            AiConfig aiConfig
    ) {
        this.jobRepository = jobRepository;
        this.documentRepository = documentRepository;
        this.chapterRepository = chapterRepository;
        this.documentService = documentService;
        this.quizService = quizService;
        this.asyncService = asyncService;
        this.config = config;
        this.aiConfig = aiConfig;
    }

    @Transactional
    public QuestionGenerationJobResponse startJob(Long chapterId, JobStartRequest request, Long adminUserId) {
        if (!aiConfig.isEnabled()) {
            throw new AiUnavailableException("AI features are globally disabled (AI_ENABLED=false).", "AI_DISABLED");
        }

        if (chapterId == null || !chapterRepository.existsById(chapterId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Chapter not found with id: " + chapterId);
        }

        if (request == null || request.documentId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Document ID must be provided");
        }

        // 1. Validate requested count
        int count = (request.questionCount() != null) ? request.questionCount() : config.getDefaultQuestions();
        if (count < 1 || count > config.getMaxQuestionsPerJob()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Requested question count must be between 1 and " + config.getMaxQuestionsPerJob() + " (requested: " + count + ")");
        }

        // 2. Validate language
        String lang = (request.language() != null && !request.language().isBlank())
                ? request.language().trim().toUpperCase()
                : "EN";
        if (!config.getLanguages().contains(lang)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Unsupported language: " + lang + ". Supported languages: " + config.getLanguages());
        }

        // 3. Validate document (FR-GEN-13)
        ChapterDocument doc = documentRepository.findById(request.documentId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Document not found with id: " + request.documentId()));

        if (!doc.getChapterId().equals(chapterId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Document with id " + doc.getId() + " does not belong to chapter " + chapterId);
        }

        if (doc.getStatus() != DocumentStatus.ACTIVE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Document is not ACTIVE (status: " + doc.getStatus() + ")");
        }

        if (doc.getExtractionStatus() != ExtractionStatus.EXTRACTED) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Document text has not been extracted successfully (status: " + doc.getExtractionStatus() + ")");
        }

        // 4. Concurrency check (partial unique index uq_jobs_chapter_pending_running)
        if (jobRepository.existsByChapterIdAndStatusIn(chapterId, List.of(JobStatus.PENDING, JobStatus.RUNNING))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "A question generation job is already active (PENDING or RUNNING) for chapter " + chapterId);
        }

        // 5. Ensure chapter draft quiz exists
        quizService.getOrCreateDraftQuiz(chapterId);

        // 6. Create job
        QuestionGenerationJob job = new QuestionGenerationJob();
        job.setChapterId(chapterId);
        job.setDocumentId(doc.getId());
        job.setRequestedCount(count);
        job.setLanguage(lang);
        job.setStatus(JobStatus.PENDING);
        job.setCreatedBy(adminUserId);

        QuestionGenerationJob saved;
        try {
            saved = jobRepository.save(job);
        } catch (DataIntegrityViolationException e) {
            log.warn("Race condition in job creation on chapter {}: {}", chapterId, e.getMessage());
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "A question generation job is already active (PENDING or RUNNING) for chapter " + chapterId);
        }

        // 7. Dispatch asynchronous processing once the job row is committed;
        //    dispatching earlier let the worker look for a row it couldn't see yet.
        dispatchAfterCommit(saved.getJobId());

        return QuestionGenerationJobResponse.fromEntity(saved, doc.getDisplayName());
    }

    @Transactional
    public QuestionGenerationJobResponse startJobWithFile(
            Long chapterId,
            MultipartFile file,
            String displayName,
            Boolean isChatbotSource,
            Integer questionCount,
            String language,
            Long adminUserId
    ) {
        if (!aiConfig.isEnabled()) {
            throw new AiUnavailableException("AI features are globally disabled (AI_ENABLED=false).", "AI_DISABLED");
        }

        // Upload and extract document using existing service
        ChapterDocumentResponse uploaded = documentService.uploadDocument(
                chapterId,
                file,
                displayName,
                isChatbotSource,
                adminUserId
        );

        if (uploaded.extractionStatus() != ExtractionStatus.EXTRACTED) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Uploaded document cannot be used for question generation because text extraction status is "
                            + uploaded.extractionStatus() + ": " + uploaded.extractionMessage());
        }

        return startJob(
                chapterId,
                new JobStartRequest(uploaded.id(), questionCount, language),
                adminUserId
        );
    }

    /**
     * Starts the async worker after the surrounding transaction commits, so the
     * worker always sees the PENDING row. Without a transaction (plain unit
     * tests) it dispatches immediately. Nothing is dispatched on rollback.
     */
    private void dispatchAfterCommit(Long jobId) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    asyncService.processJobAsync(jobId);
                }
            });
        } else {
            asyncService.processJobAsync(jobId);
        }
    }

    @Transactional(readOnly = true)
    public QuestionGenerationJobResponse getJob(Long jobId) {
        QuestionGenerationJob job = jobRepository.findById(jobId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Question generation job not found: " + jobId));

        String docName = documentRepository.findById(job.getDocumentId())
                .map(ChapterDocument::getDisplayName)
                .orElse("Unknown Document");

        return QuestionGenerationJobResponse.fromEntity(job, docName);
    }

    @Transactional(readOnly = true)
    public Page<QuestionGenerationJobResponse> listJobs(Long chapterId, JobStatus status, Pageable pageable) {
        Page<QuestionGenerationJob> page;
        if (chapterId != null && status != null) {
            page = jobRepository.findByChapterIdAndStatusOrderByCreatedAtDesc(chapterId, status, pageable);
        } else if (chapterId != null) {
            page = jobRepository.findByChapterIdOrderByCreatedAtDesc(chapterId, pageable);
        } else if (status != null) {
            page = jobRepository.findByStatusOrderByCreatedAtDesc(status, pageable);
        } else {
            page = jobRepository.findAll(pageable);
        }

        Set<Long> docIds = page.getContent().stream()
                .map(QuestionGenerationJob::getDocumentId)
                .collect(Collectors.toSet());

        Map<Long, String> docNames = documentRepository.findAllById(docIds).stream()
                .collect(Collectors.toMap(ChapterDocument::getId, ChapterDocument::getDisplayName));

        return page.map(j -> QuestionGenerationJobResponse.fromEntity(j, docNames.getOrDefault(j.getDocumentId(), "Document #" + j.getDocumentId())));
    }
}
