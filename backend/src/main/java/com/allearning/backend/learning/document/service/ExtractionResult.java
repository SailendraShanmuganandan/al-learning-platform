package com.allearning.backend.learning.document.service;

import com.allearning.backend.learning.entity.ExtractionStatus;

public record ExtractionResult(
        ExtractionStatus status,
        String extractedText,
        String extractionMessage
) {
    public static ExtractionResult extracted(String text, String message) {
        return new ExtractionResult(ExtractionStatus.EXTRACTED, text, message);
    }

    public static ExtractionResult noText(String message) {
        return new ExtractionResult(ExtractionStatus.NO_TEXT, null, message);
    }

    public static ExtractionResult failed(String message) {
        return new ExtractionResult(ExtractionStatus.FAILED, null, message);
    }
}
