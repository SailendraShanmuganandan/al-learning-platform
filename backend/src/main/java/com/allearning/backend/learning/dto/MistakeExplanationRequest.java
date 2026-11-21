package com.allearning.backend.learning.dto;

import jakarta.validation.constraints.NotNull;

public record MistakeExplanationRequest(
        @NotNull(message = "selectedOptionId is required")
        Long selectedOptionId
) {}
