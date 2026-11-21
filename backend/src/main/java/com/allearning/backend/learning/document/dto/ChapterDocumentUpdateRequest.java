package com.allearning.backend.learning.document.dto;

import com.allearning.backend.learning.entity.DocumentStatus;

public record ChapterDocumentUpdateRequest(
        String displayName,
        Boolean isChatbotSource,
        DocumentStatus status
) {}
