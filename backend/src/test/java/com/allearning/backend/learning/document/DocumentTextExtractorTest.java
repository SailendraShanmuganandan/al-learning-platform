package com.allearning.backend.learning.document;

import com.allearning.backend.learning.document.service.DocumentContentDetector;
import com.allearning.backend.learning.document.service.DocumentTextExtractor;
import com.allearning.backend.learning.document.service.ExtractionResult;
import com.allearning.backend.learning.entity.ExtractionStatus;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xslf.usermodel.XSLFSlide;
import org.apache.poi.xslf.usermodel.XSLFTextBox;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFRun;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;

import static org.junit.jupiter.api.Assertions.*;

class DocumentTextExtractorTest {

    private DocumentTextExtractor extractor;

    @BeforeEach
    void setUp() {
        extractor = new DocumentTextExtractor(2000000, 30);
    }

    @Test
    void extractsTextFromRealPdf_returnsExtracted() throws IOException {
        byte[] pdfBytes = createTextPdf("Newton's Laws of Motion - First Law of Inertia");
        ExtractionResult result = extractor.extractText(pdfBytes, DocumentContentDetector.MIME_PDF);

        assertEquals(ExtractionStatus.EXTRACTED, result.status());
        assertNotNull(result.extractedText());
        assertTrue(result.extractedText().contains("Newton's Laws of Motion"));
        assertNull(result.extractionMessage());
    }

    @Test
    void pdfWithNoText_returnsNoText() throws IOException {
        byte[] emptyPdfBytes = createEmptyPdf();
        ExtractionResult result = extractor.extractText(emptyPdfBytes, DocumentContentDetector.MIME_PDF);

        assertEquals(ExtractionStatus.NO_TEXT, result.status());
        assertNull(result.extractedText());
        assertNotNull(result.extractionMessage());
        assertTrue(result.extractionMessage().contains("Scanned or image-only"));
    }

    @Test
    void extractsTextFromRealDocx_returnsExtracted() throws IOException {
        byte[] docxBytes = createDocx("Cellular Respiration and Photosynthesis Lecture Notes");
        ExtractionResult result = extractor.extractText(docxBytes, DocumentContentDetector.MIME_DOCX);

        assertEquals(ExtractionStatus.EXTRACTED, result.status());
        assertNotNull(result.extractedText());
        assertTrue(result.extractedText().contains("Cellular Respiration and Photosynthesis"));
        assertNull(result.extractionMessage());
    }

    @Test
    void extractsTextFromRealPptx_returnsExtracted() throws IOException {
        byte[] pptxBytes = createPptx("Thermodynamics Presentation Slide 1 Overview");
        ExtractionResult result = extractor.extractText(pptxBytes, DocumentContentDetector.MIME_PPTX);

        assertEquals(ExtractionStatus.EXTRACTED, result.status());
        assertNotNull(result.extractedText());
        assertTrue(result.extractedText().contains("Thermodynamics Presentation"));
        assertNull(result.extractionMessage());
    }

    @Test
    void corruptedFile_returnsFailedWithSafeMessage() {
        byte[] corruptBytes = new byte[] { '%', 'P', 'D', 'F', '-', '1', '.', '4', 0x00, 0x12, 0x34, 0x56, (byte) 0xFF };
        ExtractionResult result = extractor.extractText(corruptBytes, DocumentContentDetector.MIME_PDF);

        assertEquals(ExtractionStatus.FAILED, result.status());
        assertNull(result.extractedText());
        assertNotNull(result.extractionMessage());
        assertFalse(result.extractionMessage().isBlank());
    }

    @Test
    void capsExtractedTextLength_whenExceedsLimit() throws IOException {
        DocumentTextExtractor smallCapExtractor = new DocumentTextExtractor(20, 30);
        byte[] pdfBytes = createTextPdf("This is a rather long sentence that exceeds the small character cap");
        ExtractionResult result = smallCapExtractor.extractText(pdfBytes, DocumentContentDetector.MIME_PDF);

        assertEquals(ExtractionStatus.EXTRACTED, result.status());
        assertNotNull(result.extractedText());
        assertEquals(20, result.extractedText().length());
        assertNotNull(result.extractionMessage());
        assertTrue(result.extractionMessage().contains("truncated"));
    }

    public static byte[] createTextPdf(String text) throws IOException {
        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage();
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                cs.newLineAtOffset(50, 700);
                cs.showText(text);
                cs.endText();
            }
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            doc.save(baos);
            return baos.toByteArray();
        }
    }

    public static byte[] createEmptyPdf() throws IOException {
        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage();
            doc.addPage(page);
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            doc.save(baos);
            return baos.toByteArray();
        }
    }

    public static byte[] createDocx(String text) throws IOException {
        try (XWPFDocument doc = new XWPFDocument()) {
            XWPFParagraph p = doc.createParagraph();
            XWPFRun r = p.createRun();
            r.setText(text);
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            doc.write(baos);
            return baos.toByteArray();
        }
    }

    public static byte[] createPptx(String text) throws IOException {
        try (XMLSlideShow ppt = new XMLSlideShow()) {
            XSLFSlide slide = ppt.createSlide();
            XSLFTextBox textBox = slide.createTextBox();
            textBox.addNewTextParagraph().addNewTextRun().setText(text);
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            ppt.write(baos);
            return baos.toByteArray();
        }
    }
}
