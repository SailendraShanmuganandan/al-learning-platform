package com.allearning.backend.learning.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.OffsetDateTime;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record StudyAdviceResponse(
        String adviceText,
        List<StudyAdviceItem> recommendedItems,
        OffsetDateTime generatedAt
) {
    public record StudyAdviceItem(
            String key,
            RecommendationType type,
            String title,
            String reason,
            RecommendationTarget target
    ) {}
}
