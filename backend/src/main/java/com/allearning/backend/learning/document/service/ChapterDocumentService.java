package com.allearning.backend.learning.document.service;

import com.allearning.backend.academic.repository.ChapterRepository;
import com.allearning.backend.learning.document.dto.ChapterDocumentResponse;
import com.allearning.backend.learning.document.dto.ChapterDocumentUpdateRequest;
import com.allearning.backend.learning.document.storage.DocumentStorage;
import com.allearning.backend.learning.document.storage.LocalDocumentStorage;
import com.allearning.backend.learning.entity.ChapterDocument;
import com.allearning.backend.learning.entity.DocumentStatus;
import com.allearning.backend.learning.entity.ExtractionStatus;
import com.allearning.backend.learning.repository.ChapterDocumentRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Paths;
import java.util.List;

@Service
public class ChapterDocumentService {

    private static final Logger log = LoggerFactory.getLogger(ChapterDocumentService.class);

    private final ChapterDocumentRepository chapterDocumentRepository;
    private final ChapterRepository chapterRepository;
    private final DocumentStorage documentStorage;
    private final DocumentContentDetector contentDetector;
    private final DocumentTextExtractor textExtractor;
    private final long maxFileSizeBytes;

    public ChapterDocumentService(
            ChapterDocumentRepository chapterDocumentRepository,
            ChapterRepository chapterRepository,
            DocumentStorage documentStorage,
            DocumentContentDetector contentDetector,
            DocumentTextExtractor textExtractor,
            @Value("${app.storage.documents-max-size-mb:20}") int maxFileSizeMb
    ) {
        this.chapterDocumentRepository = chapterDocumentRepository;
        this.chapterRepository = chapterRepository;
        this.documentStorage = documentStorage;
        this.contentDetector = contentDetector;
        this.textExtractor = textExtractor;
        this.maxFileSizeBytes = (long) maxFileSizeMb * 1024 * 1024;
    }

    @Transactional
    public ChapterDocumentResponse uploadDocument(
            Long chapterId,
            MultipartFile file,
            String displayName,
            Boolean isChatbotSource,
            Long adminUserId
    ) {
        if (chapterId == null || !chapterRepository.existsById(chapterId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Chapter not found with id: " + chapterId);
        }

        if (file == null || file.isEmpty() || file.getSize() == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Document file cannot be empty");
        }

        if (file.getSize() > this.maxFileSizeBytes) {
            long maxMb = this.maxFileSizeBytes / (1024 * 1024);
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Document file exceeds maximum allowed limit of " + maxMb + " MB");
        }

        byte[] fileBytes;
        try {
            fileBytes = file.getBytes();
        } catch (IOException e) {
            log.error("Failed to read uploaded file stream", e);
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Failed to read uploaded document stream");
        }

        // 1. Content validation by magic bytes / file content (not by extension or client Content-Type)
        String detectedContentType = contentDetector.detectContentType(fileBytes);
        if (!contentDetector.isAllowed(detectedContentType)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Unsupported document content type. Only PDF, DOCX, and PPTX documents are allowed. Detected: " + detectedContentType);
        }

        // 2. Sanitize original filename (safe from path traversal)
        String rawOriginalFilename = file.getOriginalFilename();
        String originalFilename;
        if (rawOriginalFilename != null && !rawOriginalFilename.isBlank()) {
            originalFilename = Paths.get(rawOriginalFilename).getFileName().toString();
        } else {
            originalFilename = "document" + LocalDocumentStorage.extensionForContentType(detectedContentType);
        }

        String finalDisplayName = (displayName != null && !displayName.isBlank())
                ? displayName.trim()
                : originalFilename;

        // 3. Store the binary file under a random UUID-based storage key (never derived from user input)
        String storageKey = documentStorage.store(
                new ByteArrayInputStream(fileBytes),
                detectedContentType,
                fileBytes.length
        );

        // 4. Extract text with timeout, character cap, and abuse protection
        ExtractionResult extractionResult = textExtractor.extractText(fileBytes, detectedContentType);

        // 5. Chatbot source flag logic:
        // isChatbotSource can only be true when status is ACTIVE and extraction_status is EXTRACTED
        boolean requestedChatbot = Boolean.TRUE.equals(isChatbotSource);
        boolean effectiveChatbot = requestedChatbot && extractionResult.status() == ExtractionStatus.EXTRACTED;

        // 6. Save document record (row and file are saved in all 3 status cases: EXTRACTED, NO_TEXT, FAILED)
        ChapterDocument doc = new ChapterDocument();
        doc.setChapterId(chapterId);
        doc.setDisplayName(finalDisplayName);
        doc.setOriginalFileName(originalFilename);
        doc.setContentType(detectedContentType);
        doc.setSizeBytes((long) fileBytes.length);
        doc.setStorageKey(storageKey);
        doc.setUploadedBy(adminUserId);
        doc.setStatus(DocumentStatus.ACTIVE);
        doc.setExtractionStatus(extractionResult.status());
        doc.setExtractedText(extractionResult.extractedText());
        doc.setExtractionMessage(extractionResult.extractionMessage());
        doc.setChatbotSource(effectiveChatbot);

        ChapterDocument saved = chapterDocumentRepository.save(doc);
        log.info("Saved chapter document id={} for chapterId={} (extractionStatus={}, isChatbotSource={})",
                saved.getId(), chapterId, saved.getExtractionStatus(), saved.isChatbotSource());

        return ChapterDocumentResponse.fromEntity(saved);
    }

    @Transactional(readOnly = true)
    public List<ChapterDocumentResponse> listDocuments(Long chapterId, boolean includeRemoved) {
        if (chapterId == null || !chapterRepository.existsById(chapterId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Chapter not found with id: " + chapterId);
        }

        List<ChapterDocument> docs = includeRemoved
                ? chapterDocumentRepository.findByChapterIdOrderByCreatedAtDesc(chapterId)
                : chapterDocumentRepository.findByChapterIdAndStatusOrderByCreatedAtDesc(chapterId, DocumentStatus.ACTIVE);

        return docs.stream()
                .map(ChapterDocumentResponse::fromEntity)
                .toList();
    }

    @Transactional
    public ChapterDocumentResponse updateDocument(Long documentId, ChapterDocumentUpdateRequest request) {
        ChapterDocument doc = chapterDocumentRepository.findById(documentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Document not found with id: " + documentId));

        if (doc.getStatus() == DocumentStatus.REMOVED) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Removed documents cannot be modified or reactivated");
        }

        if (request.status() == DocumentStatus.REMOVED) {
            doc.setStatus(DocumentStatus.REMOVED);
            doc.setChatbotSource(false); // removing makes it unusable for generation and the chatbot
        } else if (request.status() == DocumentStatus.ACTIVE && doc.getStatus() == DocumentStatus.REMOVED) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A removed document cannot be un-removed in this version");
        }

        if (request.displayName() != null) {
            if (request.displayName().isBlank()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Display name cannot be blank");
            }
            doc.setDisplayName(request.displayName().trim());
        }

        if (request.isChatbotSource() != null) {
            if (request.isChatbotSource()) {
                if (doc.getStatus() != DocumentStatus.ACTIVE || doc.getExtractionStatus() != ExtractionStatus.EXTRACTED) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                            "Document cannot be used as a chatbot source: only ACTIVE documents with extraction status EXTRACTED can be used as chatbot sources (current status: "
                                    + doc.getStatus() + ", extraction: " + doc.getExtractionStatus() + ")");
                }
                doc.setChatbotSource(true);
            } else {
                doc.setChatbotSource(false);
            }
        }

        ChapterDocument saved = chapterDocumentRepository.save(doc);
        return ChapterDocumentResponse.fromEntity(saved);
    }

    // =========================================================================
    // STEP 4 - Service Methods for Later Features (no endpoints)
    // =========================================================================

    /**
     * Returns documents for a chapter usable for AI question generation (ACTIVE + EXTRACTED).
     */
    @Transactional(readOnly = true)
    public List<ChapterDocument> findUsableForGeneration(Long chapterId) {
        return chapterDocumentRepository.findByChapterIdAndStatusAndExtractionStatusOrderByCreatedAtDesc(
                chapterId, DocumentStatus.ACTIVE, ExtractionStatus.EXTRACTED);
    }

    /**
     * Retrieves the extracted text of a document for AI processing.
     * Only accessible for ACTIVE documents with EXTRACTED status.
     */
    @Transactional(readOnly = true)
    public String getExtractedText(Long documentId) {
        ChapterDocument doc = chapterDocumentRepository.findById(documentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Document not found with id: " + documentId));

        if (doc.getStatus() != DocumentStatus.ACTIVE || doc.getExtractionStatus() != ExtractionStatus.EXTRACTED) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Document is not active or text has not been extracted (status: " + doc.getStatus()
                            + ", extractionStatus: " + doc.getExtractionStatus() + ")");
        }

        return doc.getExtractedText();
    }

    /**
     * Returns documents for a chapter designated as grounded chatbot sources (ACTIVE + EXTRACTED + isChatbotSource).
     */
    @Transactional(readOnly = true)
    public List<ChapterDocument> findChatbotSources(Long chapterId) {
        return chapterDocumentRepository.findByChapterIdAndStatusAndExtractionStatusAndIsChatbotSourceTrueOrderByCreatedAtDesc(
                chapterId, DocumentStatus.ACTIVE, ExtractionStatus.EXTRACTED);
    }
}
