package com.allearning.backend.learning.dto;

import java.util.List;

public record StudyAdviceAiResponse(
        String advice,
        List<String> recommendedItemKeys
) {}
