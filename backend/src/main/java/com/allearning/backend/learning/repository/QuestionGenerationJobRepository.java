package com.allearning.backend.learning.repository;

import com.allearning.backend.learning.entity.JobStatus;
import com.allearning.backend.learning.entity.QuestionGenerationJob;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;

@Repository
public interface QuestionGenerationJobRepository extends JpaRepository<QuestionGenerationJob, Long> {

    List<QuestionGenerationJob> findByDocumentIdOrderByCreatedAtDesc(Long documentId);

    List<QuestionGenerationJob> findByStatus(JobStatus status);

    boolean existsByChapterIdAndStatusIn(Long chapterId, Collection<JobStatus> statuses);

    List<QuestionGenerationJob> findByStatusIn(Collection<JobStatus> statuses);

    List<QuestionGenerationJob> findByStatusAndStartedAtBefore(JobStatus status, OffsetDateTime threshold);

    List<QuestionGenerationJob> findByStatusAndCreatedAtBefore(JobStatus status, OffsetDateTime threshold);

    Page<QuestionGenerationJob> findByChapterIdOrderByCreatedAtDesc(Long chapterId, Pageable pageable);

    Page<QuestionGenerationJob> findByChapterIdAndStatusOrderByCreatedAtDesc(Long chapterId, JobStatus status, Pageable pageable);

    Page<QuestionGenerationJob> findByStatusOrderByCreatedAtDesc(JobStatus status, Pageable pageable);

    /**
     * Atomically moves a job from {@code expected} to {@code target} and sets
     * {@code startedAt}. Returns 1 for the one caller that wins, 0 if the job is
     * missing or already moved on (claimed by another worker, failed by cleanup).
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Transactional
    @Query("UPDATE QuestionGenerationJob j SET j.status = :target, j.startedAt = :startedAt "
            + "WHERE j.jobId = :jobId AND j.status = :expected")
    int claimJob(
            @Param("jobId") Long jobId,
            @Param("expected") JobStatus expected,
            @Param("target") JobStatus target,
            @Param("startedAt") OffsetDateTime startedAt
    );

    @Query("SELECT COUNT(j) FROM QuestionGenerationJob j WHERE j.status = :status AND j.completedAt >= :since")
    long countByStatusAndCompletedAtGreaterThanEqual(
            @Param("status") JobStatus status,
            @Param("since") OffsetDateTime since
    );
}
