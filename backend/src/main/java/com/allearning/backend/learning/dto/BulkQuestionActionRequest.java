package com.allearning.backend.learning.dto;

import java.util.List;

public record BulkQuestionActionRequest(
        List<Long> ids
) {}
