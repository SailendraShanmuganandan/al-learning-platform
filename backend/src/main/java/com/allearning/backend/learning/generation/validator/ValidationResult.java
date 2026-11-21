package com.allearning.backend.learning.generation.validator;

import com.allearning.backend.learning.entity.QuestionDifficulty;

import java.util.List;

public record ValidationResult(
        boolean valid,
        String rejectionReason,
        ValidatedQuestionData data
) {
    public static ValidationResult valid(ValidatedQuestionData data) {
        return new ValidationResult(true, null, data);
    }

    public static ValidationResult invalid(String reason) {
        return new ValidationResult(false, reason, null);
    }

    public record ValidatedQuestionData(
            String questionText,
            List<String> options,
            int correctIndex,
            String explanation,
            String rawTopicName,
            QuestionDifficulty difficulty,
            String verbatimExcerpt
    ) {}
}
