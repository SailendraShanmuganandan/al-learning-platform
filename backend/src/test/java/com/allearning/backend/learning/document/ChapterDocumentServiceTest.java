package com.allearning.backend.learning.document;

import com.allearning.backend.academic.repository.ChapterRepository;
import com.allearning.backend.learning.document.dto.ChapterDocumentResponse;
import com.allearning.backend.learning.document.dto.ChapterDocumentUpdateRequest;
import com.allearning.backend.learning.document.service.ChapterDocumentService;
import com.allearning.backend.learning.document.service.DocumentContentDetector;
import com.allearning.backend.learning.document.service.DocumentTextExtractor;
import com.allearning.backend.learning.document.storage.DocumentStorage;
import com.allearning.backend.learning.entity.ChapterDocument;
import com.allearning.backend.learning.entity.DocumentStatus;
import com.allearning.backend.learning.entity.ExtractionStatus;
import com.allearning.backend.learning.repository.ChapterDocumentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ChapterDocumentServiceTest {

    private ChapterDocumentRepository chapterDocumentRepository;
    private ChapterRepository chapterRepository;
    private DocumentStorage documentStorage;
    private DocumentContentDetector contentDetector;
    private DocumentTextExtractor textExtractor;

    private ChapterDocumentService service;

    @BeforeEach
    void setUp() {
        chapterDocumentRepository = mock(ChapterDocumentRepository.class);
        chapterRepository = mock(ChapterRepository.class);
        documentStorage = mock(DocumentStorage.class);
        contentDetector = mock(DocumentContentDetector.class);
        textExtractor = mock(DocumentTextExtractor.class);

        service = new ChapterDocumentService(
                chapterDocumentRepository,
                chapterRepository,
                documentStorage,
                contentDetector,
                textExtractor,
                20
        );
    }

    @Test
    void findUsableForGeneration_filtersOnlyActiveAndExtracted() {
        Long chapterId = 101L;

        ChapterDocument usableDoc = new ChapterDocument();
        usableDoc.setDocumentId(1L);
        usableDoc.setChapterId(chapterId);
        usableDoc.setStatus(DocumentStatus.ACTIVE);
        usableDoc.setExtractionStatus(ExtractionStatus.EXTRACTED);
        usableDoc.setExtractedText("Valid curriculum text for generation");

        when(chapterDocumentRepository.findByChapterIdAndStatusAndExtractionStatusOrderByCreatedAtDesc(
                chapterId, DocumentStatus.ACTIVE, ExtractionStatus.EXTRACTED
        )).thenReturn(List.of(usableDoc));

        List<ChapterDocument> result = service.findUsableForGeneration(chapterId);
        assertEquals(1, result.size());
        assertEquals(1L, result.get(0).getId());
        assertEquals("Valid curriculum text for generation", result.get(0).getExtractedText());

        verify(chapterDocumentRepository).findByChapterIdAndStatusAndExtractionStatusOrderByCreatedAtDesc(
                chapterId, DocumentStatus.ACTIVE, ExtractionStatus.EXTRACTED
        );
    }

    @Test
    void getExtractedText_succeedsOnlyForActiveExtractedDocument() {
        Long docId = 2L;
        ChapterDocument doc = new ChapterDocument();
        doc.setDocumentId(docId);
        doc.setStatus(DocumentStatus.ACTIVE);
        doc.setExtractionStatus(ExtractionStatus.EXTRACTED);
        doc.setExtractedText("Extracted text of active document");

        when(chapterDocumentRepository.findById(docId)).thenReturn(Optional.of(doc));

        String text = service.getExtractedText(docId);
        assertEquals("Extracted text of active document", text);
    }

    @Test
    void getExtractedText_throwsBadRequestForRemovedOrNonExtracted() {
        Long removedId = 3L;
        ChapterDocument removedDoc = new ChapterDocument();
        removedDoc.setDocumentId(removedId);
        removedDoc.setStatus(DocumentStatus.REMOVED);
        removedDoc.setExtractionStatus(ExtractionStatus.EXTRACTED);
        when(chapterDocumentRepository.findById(removedId)).thenReturn(Optional.of(removedDoc));

        ResponseStatusException ex1 = assertThrows(ResponseStatusException.class, () -> service.getExtractedText(removedId));
        assertEquals(HttpStatus.BAD_REQUEST, ex1.getStatusCode());

        Long noTextId = 4L;
        ChapterDocument noTextDoc = new ChapterDocument();
        noTextDoc.setDocumentId(noTextId);
        noTextDoc.setStatus(DocumentStatus.ACTIVE);
        noTextDoc.setExtractionStatus(ExtractionStatus.NO_TEXT);
        when(chapterDocumentRepository.findById(noTextId)).thenReturn(Optional.of(noTextDoc));

        ResponseStatusException ex2 = assertThrows(ResponseStatusException.class, () -> service.getExtractedText(noTextId));
        assertEquals(HttpStatus.BAD_REQUEST, ex2.getStatusCode());
    }

    @Test
    void findChatbotSources_filtersActiveExtractedAndChatbotFlag() {
        Long chapterId = 101L;
        ChapterDocument botDoc = new ChapterDocument();
        botDoc.setDocumentId(5L);
        botDoc.setStatus(DocumentStatus.ACTIVE);
        botDoc.setExtractionStatus(ExtractionStatus.EXTRACTED);
        botDoc.setChatbotSource(true);

        when(chapterDocumentRepository.findByChapterIdAndStatusAndExtractionStatusAndIsChatbotSourceTrueOrderByCreatedAtDesc(
                chapterId, DocumentStatus.ACTIVE, ExtractionStatus.EXTRACTED
        )).thenReturn(List.of(botDoc));

        List<ChapterDocument> result = service.findChatbotSources(chapterId);
        assertEquals(1, result.size());
        assertTrue(result.get(0).isChatbotSource());
    }

    @Test
    void updateDocument_renameWorks() {
        Long docId = 10L;
        ChapterDocument doc = new ChapterDocument();
        doc.setDocumentId(docId);
        doc.setDisplayName("Old Name");
        doc.setOriginalFileName("test.pdf");
        doc.setStatus(DocumentStatus.ACTIVE);
        doc.setExtractionStatus(ExtractionStatus.EXTRACTED);

        when(chapterDocumentRepository.findById(docId)).thenReturn(Optional.of(doc));
        when(chapterDocumentRepository.save(any(ChapterDocument.class))).thenAnswer(i -> i.getArgument(0));

        ChapterDocumentResponse res = service.updateDocument(docId, new ChapterDocumentUpdateRequest("New Display Name", null, null));
        assertEquals("New Display Name", res.displayName());
    }

    @Test
    void updateDocument_rejectsChatbotSourceForNonExtractedDocument() {
        Long docId = 11L;
        ChapterDocument doc = new ChapterDocument();
        doc.setDocumentId(docId);
        doc.setStatus(DocumentStatus.ACTIVE);
        doc.setExtractionStatus(ExtractionStatus.NO_TEXT);

        when(chapterDocumentRepository.findById(docId)).thenReturn(Optional.of(doc));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () ->
                service.updateDocument(docId, new ChapterDocumentUpdateRequest(null, true, null))
        );
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
        assertTrue(ex.getReason().contains("only ACTIVE documents with extraction status EXTRACTED"));
    }

    @Test
    void updateDocument_softRemovalKeepsRowAndDisablesChatbotSource() {
        Long docId = 12L;
        ChapterDocument doc = new ChapterDocument();
        doc.setDocumentId(docId);
        doc.setStatus(DocumentStatus.ACTIVE);
        doc.setExtractionStatus(ExtractionStatus.EXTRACTED);
        doc.setChatbotSource(true);

        when(chapterDocumentRepository.findById(docId)).thenReturn(Optional.of(doc));
        when(chapterDocumentRepository.save(any(ChapterDocument.class))).thenAnswer(i -> i.getArgument(0));

        ChapterDocumentResponse res = service.updateDocument(docId, new ChapterDocumentUpdateRequest(null, null, DocumentStatus.REMOVED));
        assertEquals(DocumentStatus.REMOVED, res.status());
        assertFalse(res.isChatbotSource());
        assertFalse(doc.isChatbotSource());
        assertEquals(DocumentStatus.REMOVED, doc.getStatus());

        // Subsequent update attempt on removed document is rejected
        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () ->
                service.updateDocument(docId, new ChapterDocumentUpdateRequest("Try rename", null, null))
        );
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
        assertTrue(ex.getReason().contains("Removed documents cannot be modified"));
    }
}
