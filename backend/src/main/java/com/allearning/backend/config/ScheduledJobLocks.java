package com.allearning.backend.config;

/**
 * ShedLock lock names (rows in the {@code shedlock} table), one per scheduled
 * job. A job runs on one instance at a time per name. Keep names stable: a
 * rename while an old instance is still running lets both run once.
 */
public final class ScheduledJobLocks {

    public static final String ORDER_EXPIRY = "orderExpiry";
    public static final String GENERATION_STUCK_JOB_CLEANUP = "generationStuckJobCleanup";
    public static final String STUDY_SESSION_CLEANUP = "studySessionCleanup";

    private ScheduledJobLocks() {
    }
}
