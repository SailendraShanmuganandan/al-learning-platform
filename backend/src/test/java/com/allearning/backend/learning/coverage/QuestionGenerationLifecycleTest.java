package com.allearning.backend.learning.coverage;

import com.allearning.backend.academic.entity.Chapter;
import com.allearning.backend.ai.provider.MockAiProvider;
import com.allearning.backend.learning.entity.ChapterDocument;
import com.allearning.backend.learning.entity.ExtractionStatus;
import com.allearning.backend.learning.entity.JobStatus;
import com.allearning.backend.learning.entity.Question;
import com.allearning.backend.learning.entity.QuestionGenerationJob;
import com.allearning.backend.learning.entity.QuestionSource;
import com.allearning.backend.learning.entity.QuestionStatus;
import com.allearning.backend.learning.generation.dto.JobStartRequest;
import com.allearning.backend.learning.generation.scheduler.StuckJobCleanupScheduler;
import com.allearning.backend.learning.generation.service.QuestionGenerationAsyncService;
import com.allearning.backend.learning.generation.service.QuestionGenerationJobService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.AopTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Row 14: question-generation job lifecycle with the mock provider.
 * Statuses are PENDING -> RUNNING -> DONE | FAILED (JobStatus). The @Async
 * runner is invoked synchronously on its target so the test is deterministic.
 */
class QuestionGenerationLifecycleTest extends LearningIntegrationTestSupport {

    private static final String SOURCE_TEXT = String.join(" ",
            "Binary numbers use only the digits zero and one.",
            "A byte is made up of eight bits in total.",
            "Hexadecimal uses sixteen symbols including letters A to F.",
            "Two's complement represents negative integers in binary.",
            "ASCII assigns a numeric code to each printable character.",
            "Unicode supports characters from most writing systems.");

    @Autowired private QuestionGenerationJobService jobService;
    @Autowired private QuestionGenerationAsyncService asyncService;
    @Autowired private StuckJobCleanupScheduler cleanupScheduler;
    @Autowired private MockAiProvider mockProvider;

    private Chapter chapter;

    @BeforeEach
    void seed() {
        chapter = chapter(subject("ICT"), "Data Representation", 1);
        topic(chapter, "Number Systems");
    }

    @AfterEach
    void resetProvider() {
        mockProvider.setFailMode(false);
    }

    private ChapterDocument document(String text, ExtractionStatus extraction) {
        ChapterDocument d = new ChapterDocument(chapter.getChapterId(), "Notes", "notes.txt", "text/plain", 100L, "key-" + System.nanoTime(), admin.getUserId(), false);
        d.setExtractionStatus(extraction);
        d.setExtractedText(text);
        return chapterDocuments.save(d);
    }

    private QuestionGenerationJob pendingJob(ChapterDocument doc, int count) {
        QuestionGenerationJob j = new QuestionGenerationJob();
        j.setChapterId(chapter.getChapterId());
        j.setDocumentId(doc.getDocumentId());
        j.setRequestedCount(count);
        j.setLanguage("EN");
        j.setStatus(JobStatus.PENDING);
        j.setCreatedBy(admin.getUserId());
        return generationJobs.save(j);
    }

    private QuestionGenerationJob run(QuestionGenerationJob job) {
        QuestionGenerationAsyncService target = AopTestUtils.getTargetObject(asyncService);
        target.processJobAsync(job.getJobId());
        return generationJobs.findById(job.getJobId()).orElseThrow();
    }

    private List<Question> generatedQuestions(QuestionGenerationJob job) {
        return questions.findAll().stream().filter(q -> job.getJobId().equals(q.getGenerationJobId())).toList();
    }

    @Test
    @DisplayName("PENDING -> RUNNING -> DONE: questions are saved as PENDING AI questions with explanations")
    void successfulJob() {
        QuestionGenerationJob job = pendingJob(document(SOURCE_TEXT, ExtractionStatus.EXTRACTED), 3);
        assertThat(job.getStatus()).isEqualTo(JobStatus.PENDING);

        QuestionGenerationJob done = run(job);

        assertThat(done.getStatus()).isEqualTo(JobStatus.DONE);
        assertThat(done.getStartedAt()).isNotNull();
        assertThat(done.getCompletedAt()).isNotNull();
        assertThat(done.getGeneratedCount()).isEqualTo(3);
        List<Question> saved = generatedQuestions(done);
        assertThat(saved).hasSize(3).allSatisfy(q -> {
            assertThat(q.getStatus()).isEqualTo(QuestionStatus.PENDING); // BR-35: never auto-approved
            assertThat(q.getSource()).isNotEqualTo(QuestionSource.MANUAL);
            assertThat(q.getExplanation()).isNotBlank().hasSizeLessThanOrEqualTo(1200);
        });
    }

    @Test
    @DisplayName("Generated questions without an explanation or with one over 1200 characters are rejected")
    void explanationRequiredAndCapped() {
        QuestionGenerationJob job = pendingJob(document(SOURCE_TEXT + " TRIGGER_EMPTY_EXPLANATION TRIGGER_OVERLENGTH_EXPLANATION", ExtractionStatus.EXTRACTED), 10);
        // 10 requested so the whole mock batch (valid items first, trigger items last) is processed.

        QuestionGenerationJob done = run(job);

        assertThat(done.getRejectedCount()).isGreaterThanOrEqualTo(2);
        assertThat(generatedQuestions(done)).allSatisfy(q ->
                assertThat(q.getExplanation()).isNotBlank().hasSizeLessThanOrEqualTo(1200));
        assertThat(questions.findAll()).noneMatch(q -> q.getQuestionText().contains("empty explanation")
                || q.getQuestionText().contains("over-length explanation"));
    }

    @Test
    @DisplayName("A NO_TEXT document cannot start a job (400)")
    void noTextDocumentIsRejected() {
        ChapterDocument doc = document(null, ExtractionStatus.NO_TEXT);

        assertThatThrownBy(() -> jobService.startJob(chapter.getChapterId(), new JobStartRequest(doc.getDocumentId(), 5, "EN"), admin.getUserId()))
                .isInstanceOfSatisfying(ResponseStatusException.class, e -> assertThat(e.getStatusCode().value()).isEqualTo(400));
        assertThat(generationJobs.count()).isZero();
    }

    @Test
    @DisplayName("Blank extracted text fails the job with a clear message")
    void blankTextFailsTheJob() {
        QuestionGenerationJob done = run(pendingJob(document("   ", ExtractionStatus.EXTRACTED), 3));

        assertThat(done.getStatus()).isEqualTo(JobStatus.FAILED);
        assertThat(done.getErrorMessage()).isEqualTo("No extracted text found in source document.");
    }

    @Test
    @DisplayName("Provider failure leaves the job FAILED with a safe, generic message")
    void providerFailure() {
        mockProvider.setFailMode(true);

        QuestionGenerationJob done = run(pendingJob(document(SOURCE_TEXT, ExtractionStatus.EXTRACTED), 3));

        assertThat(done.getStatus()).isEqualTo(JobStatus.FAILED);
        assertThat(done.getErrorMessage())
                .startsWith("AI provider became unavailable during generation")
                .doesNotContain("Exception")
                .doesNotContain("Mock AI provider");
        assertThat(generatedQuestions(done)).isEmpty();
    }

    @Test
    @DisplayName("Cleanup fails RUNNING and PENDING jobs older than the 30-minute timeout and leaves others")
    void stuckJobsAreFailed() {
        ChapterDocument doc = document(SOURCE_TEXT, ExtractionStatus.EXTRACTED);
        QuestionGenerationJob stuckRunning = pendingJob(doc, 3);
        stuckRunning.setStatus(JobStatus.RUNNING);
        stuckRunning.setStartedAt(OffsetDateTime.now().minusMinutes(45));
        stuckRunning = generationJobs.save(stuckRunning);
        QuestionGenerationJob freshRunning = pendingJob(doc, 3);
        freshRunning.setStatus(JobStatus.RUNNING);
        freshRunning.setStartedAt(OffsetDateTime.now().minusMinutes(5));
        freshRunning = generationJobs.save(freshRunning);
        QuestionGenerationJob stalePending = new QuestionGenerationJob();
        stalePending.setChapterId(chapter.getChapterId());
        stalePending.setDocumentId(doc.getDocumentId());
        stalePending.setRequestedCount(3);
        stalePending.setLanguage("EN");
        stalePending.setStatus(JobStatus.PENDING);
        stalePending.setCreatedBy(admin.getUserId());
        stalePending.setCreatedAt(OffsetDateTime.now().minusMinutes(60)); // created_at is insert-only
        stalePending = generationJobs.save(stalePending);

        int cleaned = cleanupScheduler.cleanupStuckJobs();

        assertThat(cleaned).isEqualTo(2);
        assertThat(generationJobs.findById(stuckRunning.getJobId()).orElseThrow().getStatus()).isEqualTo(JobStatus.FAILED);
        assertThat(generationJobs.findById(stuckRunning.getJobId()).orElseThrow().getErrorMessage()).isNotBlank();
        assertThat(generationJobs.findById(freshRunning.getJobId()).orElseThrow().getStatus()).isEqualTo(JobStatus.RUNNING);
        assertThat(generationJobs.findById(stalePending.getJobId()).orElseThrow().getStatus()).isEqualTo(JobStatus.FAILED);
    }
}
