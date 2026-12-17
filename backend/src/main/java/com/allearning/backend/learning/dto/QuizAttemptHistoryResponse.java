package com.allearning.backend.learning.dto;

import org.springframework.data.domain.Page;

public record QuizAttemptHistoryResponse(
        Page<QuizAttemptHistoryItemDto> attempts,
        MyAttemptsSummary summary
) {}
