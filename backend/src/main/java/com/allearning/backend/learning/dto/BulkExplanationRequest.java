package com.allearning.backend.learning.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;

public record BulkExplanationRequest(
        @NotEmpty(message = "Question IDs must not be empty")
        @Size(max = 50, message = "Maximum 50 question IDs per bulk request")
        List<Long> ids
) {}
