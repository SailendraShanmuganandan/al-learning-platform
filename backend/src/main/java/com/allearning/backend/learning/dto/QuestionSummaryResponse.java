package com.allearning.backend.learning.dto;

import com.allearning.backend.learning.entity.DocumentStatus;
import com.allearning.backend.learning.entity.QuestionDifficulty;
import com.allearning.backend.learning.entity.QuestionSource;
import com.allearning.backend.learning.entity.QuestionStatus;

import java.time.OffsetDateTime;
import java.util.List;

public record QuestionSummaryResponse(
        Long questionId,
        Long quizId,
        Long chapterId,
        String chapterName,
        String subjectName,
        Long topicId,
        String topicName,
        String questionText,
        String explanation,
        QuestionDifficulty difficulty,
        String language,
        QuestionStatus status,
        QuestionSource source,
        Long sourceDocumentId,
        boolean sourceDocumentRemoved,
        SourceDocumentInfo sourceDocument,
        String sourceExcerpt,
        Long generationJobId,
        Long createdBy,
        String createdByName,
        OffsetDateTime createdAt,
        Long approvedBy,
        String approvedByName,
        OffsetDateTime approvedAt,
        int optionsCount,
        List<QuestionOptionResponse> options,
        long answerCount,
        Double correctRate,
        long openReportCount,
        boolean hasRecordedAnswers,
        OffsetDateTime updatedAt
) {
    public record SourceDocumentInfo(
            Long id,
            String displayName,
            DocumentStatus status
    ) {}

    // Backwards-compatible constructor without newly added extended fields
    public QuestionSummaryResponse(
            Long questionId,
            Long quizId,
            Long chapterId,
            String chapterName,
            String subjectName,
            Long topicId,
            String topicName,
            String questionText,
            QuestionDifficulty difficulty,
            String language,
            QuestionStatus status,
            QuestionSource source,
            Long sourceDocumentId,
            boolean sourceDocumentRemoved,
            int optionsCount,
            long answerCount,
            Double correctRate,
            long openReportCount,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt
    ) {
        this(
                questionId, quizId, chapterId, chapterName, subjectName, topicId, topicName,
                questionText, null, difficulty, language, status, source,
                sourceDocumentId, sourceDocumentRemoved, null, null, null,
                null, null, createdAt, null, null, null,
                optionsCount, List.of(), answerCount, correctRate, openReportCount,
                answerCount > 0, updatedAt
        );
    }
}
