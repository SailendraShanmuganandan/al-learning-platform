package com.allearning.backend.learning.dto;

import com.allearning.backend.learning.entity.QuestionDifficulty;

public record QuestionPatchRequest(
        Long topicId,
        QuestionDifficulty difficulty
) {}
