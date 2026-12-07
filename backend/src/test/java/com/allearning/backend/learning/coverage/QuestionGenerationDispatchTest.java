package com.allearning.backend.learning.coverage;

import com.allearning.backend.academic.entity.Chapter;
import com.allearning.backend.learning.entity.ChapterDocument;
import com.allearning.backend.learning.entity.ExtractionStatus;
import com.allearning.backend.learning.entity.JobStatus;
import com.allearning.backend.learning.generation.dto.JobStartRequest;
import com.allearning.backend.learning.generation.dto.QuestionGenerationJobResponse;
import com.allearning.backend.learning.generation.service.QuestionGenerationAsyncService;
import com.allearning.backend.learning.generation.service.QuestionGenerationJobService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * The async generation worker must start only after the job row is committed.
 * Before the fix, startJob dispatched inside its transaction, so the worker
 * could look for a row it couldn't see yet and leave the job PENDING until the
 * 30-minute cleanup failed it. The worker is mocked so dispatch is observable.
 */
class QuestionGenerationDispatchTest extends LearningIntegrationTestSupport {

    @MockitoBean private QuestionGenerationAsyncService asyncService;
    @Autowired private QuestionGenerationJobService jobService;
    @Autowired private PlatformTransactionManager transactionManager;

    private Chapter chapter;
    private ChapterDocument document;

    @BeforeEach
    void seed() {
        chapter = chapter(subject("ICT"), "Data Representation", 1);
        ChapterDocument d = new ChapterDocument(chapter.getChapterId(), "Notes", "notes.txt", "text/plain", 100L,
                "key-" + System.nanoTime(), admin.getUserId(), false);
        d.setExtractionStatus(ExtractionStatus.EXTRACTED);
        d.setExtractedText("A byte is made up of eight bits in total.");
        document = chapterDocuments.save(d);
    }

    @Test
    @DisplayName("The worker is dispatched after the job's transaction commits, not before")
    void dispatchedAfterCommit() {
        AtomicReference<Long> jobId = new AtomicReference<>();

        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            QuestionGenerationJobResponse job = jobService.startJob(chapter.getChapterId(),
                    new JobStartRequest(document.getDocumentId(), 3, "EN"), admin.getUserId());
            jobId.set(job.jobId());
            verify(asyncService, never()).processJobAsync(any());
        });

        verify(asyncService).processJobAsync(jobId.get());
        assertThat(generationJobs.findById(jobId.get()).orElseThrow().getStatus()).isEqualTo(JobStatus.PENDING);
    }

    @Test
    @DisplayName("Nothing is dispatched when the job's transaction rolls back")
    void notDispatchedOnRollback() {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            jobService.startJob(chapter.getChapterId(),
                    new JobStartRequest(document.getDocumentId(), 3, "EN"), admin.getUserId());
            status.setRollbackOnly();
        });

        verify(asyncService, never()).processJobAsync(any());
        assertThat(generationJobs.count()).isZero();
    }

    @Test
    @DisplayName("A plain startJob call (its own transaction) dispatches exactly once")
    void plainCallDispatchesOnce() {
        QuestionGenerationJobResponse job = jobService.startJob(chapter.getChapterId(),
                new JobStartRequest(document.getDocumentId(), 3, "EN"), admin.getUserId());

        verify(asyncService).processJobAsync(job.jobId());
    }
}
