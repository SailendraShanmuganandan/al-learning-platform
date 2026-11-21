package com.allearning.backend.learning.document.controller;

import com.allearning.backend.learning.document.dto.ChapterDocumentResponse;
import com.allearning.backend.learning.document.dto.ChapterDocumentUpdateRequest;
import com.allearning.backend.learning.document.service.ChapterDocumentService;
import com.allearning.backend.learning.service.LearningUserLookupService;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasRole('ADMIN')")
public class AdminChapterDocumentController {

    private final ChapterDocumentService chapterDocumentService;
    private final LearningUserLookupService userLookupService;

    public AdminChapterDocumentController(
            ChapterDocumentService chapterDocumentService,
            LearningUserLookupService userLookupService
    ) {
        this.chapterDocumentService = chapterDocumentService;
        this.userLookupService = userLookupService;
    }

    /**
     * POST /api/admin/chapters/{chapterId}/documents
     * Upload a new source document (PDF, DOCX, PPTX) for a chapter.
     */
    @PostMapping(value = "/chapters/{chapterId}/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ChapterDocumentResponse> uploadDocument(
            @PathVariable Long chapterId,
            @RequestParam("file") MultipartFile file,
            @RequestParam(name = "displayName", required = false) String displayName,
            @RequestParam(name = "isChatbotSource", defaultValue = "false") boolean isChatbotSource,
            Authentication authentication
    ) {
        Long adminUserId = extractAdminUserId(authentication);
        ChapterDocumentResponse response = chapterDocumentService.uploadDocument(
                chapterId,
                file,
                displayName,
                isChatbotSource,
                adminUserId
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    /**
     * GET /api/admin/chapters/{chapterId}/documents
     * Lists documents for a chapter. Extracted text and storage keys are never included.
     */
    @GetMapping("/chapters/{chapterId}/documents")
    public ResponseEntity<List<ChapterDocumentResponse>> listDocuments(
            @PathVariable Long chapterId,
            @RequestParam(name = "includeRemoved", defaultValue = "false") boolean includeRemoved
    ) {
        List<ChapterDocumentResponse> docs = chapterDocumentService.listDocuments(chapterId, includeRemoved);
        return ResponseEntity.ok(docs);
    }

    /**
     * PATCH /api/admin/documents/{id}
     * Rename, toggle chatbot source flag, or soft-remove a document.
     */
    @PatchMapping("/documents/{id}")
    public ResponseEntity<ChapterDocumentResponse> updateDocument(
            @PathVariable Long id,
            @RequestBody ChapterDocumentUpdateRequest request
    ) {
        ChapterDocumentResponse response = chapterDocumentService.updateDocument(id, request);
        return ResponseEntity.ok(response);
    }

    private Long extractAdminUserId(Authentication authentication) {
        if (authentication == null || authentication.getName() == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Unauthenticated");
        }
        Long userId = userLookupService.findUserIdByEmail(authentication.getName());
        if (userId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Admin user not found");
        }
        return userId;
    }
}
