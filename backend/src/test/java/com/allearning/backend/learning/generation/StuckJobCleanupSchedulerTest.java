package com.allearning.backend.learning.generation;

import com.allearning.backend.learning.entity.JobStatus;
import com.allearning.backend.learning.entity.QuestionGenerationJob;
import com.allearning.backend.learning.generation.config.QuestionGenerationConfig;
import com.allearning.backend.learning.generation.scheduler.StuckJobCleanupScheduler;
import com.allearning.backend.learning.repository.QuestionGenerationJobRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.OffsetDateTime;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class StuckJobCleanupSchedulerTest {

    @Mock
    private QuestionGenerationJobRepository jobRepository;

    private QuestionGenerationConfig config;
    private StuckJobCleanupScheduler scheduler;

    @BeforeEach
    void setUp() {
        config = new QuestionGenerationConfig();
        config.setJobTimeoutMinutes(30);
        scheduler = new StuckJobCleanupScheduler(jobRepository, config);
    }

    @Test
    @DisplayName("Cleans up stuck RUNNING jobs older than timeout threshold")
    void testCleanupStuckRunningJobs() {
        QuestionGenerationJob runningJob = new QuestionGenerationJob();
        runningJob.setJobId(101L);
        runningJob.setStatus(JobStatus.RUNNING);
        runningJob.setStartedAt(OffsetDateTime.now().minusMinutes(45));

        when(jobRepository.findByStatusAndStartedAtBefore(eq(JobStatus.RUNNING), any(OffsetDateTime.class)))
                .thenReturn(List.of(runningJob));
        when(jobRepository.findByStatusAndCreatedAtBefore(eq(JobStatus.PENDING), any(OffsetDateTime.class)))
                .thenReturn(Collections.emptyList());

        int cleaned = scheduler.cleanupStuckJobs();

        assertEquals(1, cleaned);
        ArgumentCaptor<QuestionGenerationJob> captor = ArgumentCaptor.forClass(QuestionGenerationJob.class);
        verify(jobRepository).save(captor.capture());

        QuestionGenerationJob saved = captor.getValue();
        assertEquals(JobStatus.FAILED, saved.getStatus());
        assertTrue(saved.getErrorMessage().contains("timed out or was interrupted"));
        assertNotNull(saved.getCompletedAt());
    }

    @Test
    @DisplayName("Cleans up stale PENDING jobs older than timeout threshold")
    void testCleanupStalePendingJobs() {
        QuestionGenerationJob pendingJob = new QuestionGenerationJob();
        pendingJob.setJobId(102L);
        pendingJob.setStatus(JobStatus.PENDING);
        pendingJob.setCreatedAt(OffsetDateTime.now().minusMinutes(60));

        when(jobRepository.findByStatusAndStartedAtBefore(eq(JobStatus.RUNNING), any(OffsetDateTime.class)))
                .thenReturn(Collections.emptyList());
        when(jobRepository.findByStatusAndCreatedAtBefore(eq(JobStatus.PENDING), any(OffsetDateTime.class)))
                .thenReturn(List.of(pendingJob));

        int cleaned = scheduler.cleanupStuckJobs();

        assertEquals(1, cleaned);
        verify(jobRepository).save(pendingJob);
        assertEquals(JobStatus.FAILED, pendingJob.getStatus());
        assertTrue(pendingJob.getErrorMessage().contains("before processing started"));
        assertNotNull(pendingJob.getCompletedAt());
    }

    @Test
    @DisplayName("Does nothing when no stuck jobs exist")
    void testNoStuckJobs() {
        when(jobRepository.findByStatusAndStartedAtBefore(eq(JobStatus.RUNNING), any(OffsetDateTime.class)))
                .thenReturn(Collections.emptyList());
        when(jobRepository.findByStatusAndCreatedAtBefore(eq(JobStatus.PENDING), any(OffsetDateTime.class)))
                .thenReturn(Collections.emptyList());

        int cleaned = scheduler.cleanupStuckJobs();

        assertEquals(0, cleaned);
        verify(jobRepository, never()).save(any());
    }

    @Test
    @DisplayName("onStartup executes cleanup successfully")
    void testOnStartupDelegatesToCleanup() {
        when(jobRepository.findByStatusAndStartedAtBefore(eq(JobStatus.RUNNING), any(OffsetDateTime.class)))
                .thenReturn(Collections.emptyList());
        when(jobRepository.findByStatusAndCreatedAtBefore(eq(JobStatus.PENDING), any(OffsetDateTime.class)))
                .thenReturn(Collections.emptyList());

        scheduler.onStartup();

        verify(jobRepository).findByStatusAndStartedAtBefore(eq(JobStatus.RUNNING), any(OffsetDateTime.class));
        verify(jobRepository).findByStatusAndCreatedAtBefore(eq(JobStatus.PENDING), any(OffsetDateTime.class));
    }
}
