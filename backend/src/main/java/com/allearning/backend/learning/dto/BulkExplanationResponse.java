package com.allearning.backend.learning.dto;

import java.util.List;

public record BulkExplanationResponse(
        List<Long> updated,
        List<SkippedQuestion> skipped
) {
    public record SkippedQuestion(Long id, String reason) {}
}
