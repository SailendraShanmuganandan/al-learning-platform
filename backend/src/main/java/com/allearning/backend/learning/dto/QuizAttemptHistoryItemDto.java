package com.allearning.backend.learning.dto;

import java.time.OffsetDateTime;

/** One completed chapter-quiz attempt in the student's cross-quiz history. */
public record QuizAttemptHistoryItemDto(
        Long attemptId,
        Long quizId,
        Long chapterId,
        String chapterName,
        String subjectName,
        int score,
        int totalMarks,
        double percentage,
        OffsetDateTime startedAt,
        OffsetDateTime completedAt
) {}
