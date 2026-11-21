package com.allearning.backend.learning.document;

import com.allearning.backend.learning.document.service.DocumentContentDetector;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class DocumentContentDetectorTest {

    private DocumentContentDetector detector;

    @BeforeEach
    void setUp() {
        detector = new DocumentContentDetector();
    }

    @Test
    void detectsRealPdf_asAllowedPdf() throws IOException {
        byte[] pdfBytes;
        try (PDDocument doc = new PDDocument()) {
            doc.addPage(new PDPage());
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            doc.save(baos);
            pdfBytes = baos.toByteArray();
        }

        String mime = detector.detectContentType(pdfBytes);
        assertEquals(DocumentContentDetector.MIME_PDF, mime);
        assertTrue(detector.isAllowed(mime));
    }

    @Test
    void rejectsExtensionSpoofedExecutable() {
        // An executable starting with DOS header magic MZ (0x4D, 0x5A)
        byte[] exeBytes = new byte[] {
                0x4D, 0x5A, (byte) 0x90, 0x00, 0x03, 0x00, 0x00, 0x00,
                0x04, 0x00, 0x00, 0x00, (byte) 0xFF, (byte) 0xFF, 0x00, 0x00
        };

        String mime = detector.detectContentType(exeBytes);
        assertNotEquals(DocumentContentDetector.MIME_PDF, mime);
        assertNotEquals(DocumentContentDetector.MIME_DOCX, mime);
        assertNotEquals(DocumentContentDetector.MIME_PPTX, mime);
        assertFalse(detector.isAllowed(mime));
    }

    @Test
    void rejectsPlainTextFileRenamedToPdf() {
        byte[] txtBytes = "Plain text content that is not a PDF file at all".getBytes(StandardCharsets.UTF_8);

        String mime = detector.detectContentType(txtBytes);
        assertEquals("text/plain", mime);
        assertFalse(detector.isAllowed(mime));
    }

    @Test
    void rejectsEmptyBytes() {
        assertThrows(IllegalArgumentException.class, () -> detector.detectContentType(new byte[0]));
        assertThrows(IllegalArgumentException.class, () -> detector.detectContentType(null));
    }
}
