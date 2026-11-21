package com.allearning.backend.learning.repository;

import com.allearning.backend.learning.entity.ChapterDocument;
import com.allearning.backend.learning.entity.DocumentStatus;
import com.allearning.backend.learning.entity.ExtractionStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ChapterDocumentRepository extends JpaRepository<ChapterDocument, Long> {

    List<ChapterDocument> findByChapterIdOrderByCreatedAtDesc(Long chapterId);

    List<ChapterDocument> findByChapterIdAndStatusOrderByCreatedAtDesc(Long chapterId, DocumentStatus status);

    List<ChapterDocument> findByChapterIdAndStatusAndExtractionStatusOrderByCreatedAtDesc(
            Long chapterId, DocumentStatus status, ExtractionStatus extractionStatus);

    List<ChapterDocument> findByChapterIdAndStatusAndExtractionStatusAndIsChatbotSourceTrueOrderByCreatedAtDesc(
            Long chapterId, DocumentStatus status, ExtractionStatus extractionStatus);
}
