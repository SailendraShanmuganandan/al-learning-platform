package com.allearning.backend.learning.document.dto;

import com.allearning.backend.learning.entity.ChapterDocument;
import com.allearning.backend.learning.entity.DocumentStatus;
import com.allearning.backend.learning.entity.ExtractionStatus;

import java.time.OffsetDateTime;

public record ChapterDocumentResponse(
        Long id,
        Long chapterId,
        String displayName,
        String originalFileName,
        String contentType,
        Long sizeBytes,
        ExtractionStatus extractionStatus,
        String extractionMessage,
        boolean isChatbotSource,
        DocumentStatus status,
        Long uploadedBy,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
) {
    public static ChapterDocumentResponse fromEntity(ChapterDocument doc) {
        return new ChapterDocumentResponse(
                doc.getId(),
                doc.getChapterId(),
                doc.getDisplayName(),
                doc.getOriginalFileName(),
                doc.getContentType(),
                doc.getSizeBytes(),
                doc.getExtractionStatus(),
                doc.getExtractionMessage(),
                doc.isChatbotSource(),
                doc.getStatus(),
                doc.getUploadedBy(),
                doc.getCreatedAt(),
                doc.getUpdatedAt()
        );
    }
}
