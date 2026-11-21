package com.allearning.backend.learning.generation.dto;

import com.allearning.backend.learning.entity.JobStatus;
import com.allearning.backend.learning.entity.QuestionGenerationJob;

import java.time.OffsetDateTime;

public record QuestionGenerationJobResponse(
        Long jobId,
        Long chapterId,
        Long documentId,
        String documentDisplayName,
        JobStatus status,
        int requestedCount,
        int generatedCount,
        int rejectedCount,
        String language,
        String errorMessage,
        Long createdBy,
        OffsetDateTime createdAt,
        OffsetDateTime startedAt,
        OffsetDateTime completedAt
) {
    public static QuestionGenerationJobResponse fromEntity(QuestionGenerationJob job, String documentDisplayName) {
        return new QuestionGenerationJobResponse(
                job.getJobId(),
                job.getChapterId(),
                job.getDocumentId(),
                documentDisplayName,
                job.getStatus(),
                job.getRequestedCount(),
                job.getGeneratedCount(),
                job.getRejectedCount(),
                job.getLanguage(),
                job.getErrorMessage(),
                job.getCreatedBy(),
                job.getCreatedAt(),
                job.getStartedAt(),
                job.getCompletedAt()
        );
    }
}
