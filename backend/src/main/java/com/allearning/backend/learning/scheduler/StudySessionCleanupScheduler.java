package com.allearning.backend.learning.scheduler;

import com.allearning.backend.config.ScheduledJobLocks;
import com.allearning.backend.learning.service.StudySessionService;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Marks overdue ACTIVE study sessions ABANDONED (every 10 minutes by default),
 * on one instance at a time (ShedLock). The work is in
 * {@link StudySessionService#cleanupExpiredSessions()}, which runs in its own
 * transaction inside the lock.
 */
@Component
public class StudySessionCleanupScheduler {

    private final StudySessionService studySessionService;

    public StudySessionCleanupScheduler(StudySessionService studySessionService) {
        this.studySessionService = studySessionService;
    }

    @Scheduled(fixedDelayString = "${app.learning.study-session-cleanup-interval:600000}")
    @SchedulerLock(
            name = ScheduledJobLocks.STUDY_SESSION_CLEANUP,
            lockAtMostFor = "${app.scheduling.lock.study-session-cleanup.at-most-for:PT10M}",
            lockAtLeastFor = "${app.scheduling.lock.study-session-cleanup.at-least-for:PT1M}"
    )
    public void runCleanup() {
        studySessionService.cleanupExpiredSessions();
    }
}
