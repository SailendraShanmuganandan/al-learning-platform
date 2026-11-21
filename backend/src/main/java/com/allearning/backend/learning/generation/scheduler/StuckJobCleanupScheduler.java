package com.allearning.backend.learning.generation.scheduler;

import com.allearning.backend.learning.entity.JobStatus;
import com.allearning.backend.learning.entity.QuestionGenerationJob;
import com.allearning.backend.learning.generation.config.QuestionGenerationConfig;
import com.allearning.backend.learning.repository.QuestionGenerationJobRepository;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;

@Component
@ConditionalOnProperty(name = "app.generation.scheduler-enabled", havingValue = "true", matchIfMissing = true)
public class StuckJobCleanupScheduler {

    private static final Logger log = LoggerFactory.getLogger(StuckJobCleanupScheduler.class);

    private final QuestionGenerationJobRepository jobRepository;
    private final QuestionGenerationConfig config;

    public StuckJobCleanupScheduler(
            QuestionGenerationJobRepository jobRepository,
            QuestionGenerationConfig config
    ) {
        this.jobRepository = jobRepository;
        this.config = config;
    }

    @PostConstruct
    public void onStartup() {
        log.info("Running initial check for stuck question generation jobs on application startup...");
        cleanupStuckJobs();
    }

    @Scheduled(cron = "${app.generation.cleanup-cron:0 */2 * * * *}")
    @Transactional
    public int cleanupStuckJobs() {
        OffsetDateTime threshold = OffsetDateTime.now().minusMinutes(config.getJobTimeoutMinutes());
        int cleanedCount = 0;

        // 1. Stuck RUNNING jobs
        List<QuestionGenerationJob> stuckRunning = jobRepository.findByStatusAndStartedAtBefore(JobStatus.RUNNING, threshold);
        for (QuestionGenerationJob job : stuckRunning) {
            log.warn("Marking stuck RUNNING question generation job id={} as FAILED (startedAt: {})",
                    job.getJobId(), job.getStartedAt());
            job.setStatus(JobStatus.FAILED);
            job.setErrorMessage("Job timed out or was interrupted (exceeded " + config.getJobTimeoutMinutes() + " minutes timeout).");
            job.setCompletedAt(OffsetDateTime.now());
            jobRepository.save(job);
            cleanedCount++;
        }

        // 2. Old PENDING jobs
        List<QuestionGenerationJob> stuckPending = jobRepository.findByStatusAndCreatedAtBefore(JobStatus.PENDING, threshold);
        for (QuestionGenerationJob job : stuckPending) {
            log.warn("Marking stale PENDING question generation job id={} as FAILED (createdAt: {})",
                    job.getJobId(), job.getCreatedAt());
            job.setStatus(JobStatus.FAILED);
            job.setErrorMessage("Job timed out or was interrupted before processing started.");
            job.setCompletedAt(OffsetDateTime.now());
            jobRepository.save(job);
            cleanedCount++;
        }

        if (cleanedCount > 0) {
            log.info("Cleaned up {} stuck question generation jobs", cleanedCount);
        }
        return cleanedCount;
    }
}
