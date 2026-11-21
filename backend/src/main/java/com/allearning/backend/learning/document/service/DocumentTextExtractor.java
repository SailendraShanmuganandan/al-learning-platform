package com.allearning.backend.learning.document.service;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.sl.extractor.SlideShowExtractor;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xwpf.extractor.XWPFWordExtractor;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.util.concurrent.*;
import java.util.regex.Pattern;

@Component
public class DocumentTextExtractor {

    private static final Logger log = LoggerFactory.getLogger(DocumentTextExtractor.class);

    private static final Pattern EXCESSIVE_SPACES = Pattern.compile("[ \\t\\x0B\\f]+");
    private static final Pattern EXCESSIVE_NEWLINES = Pattern.compile("(\\r?\\n){3,}");
    private static final Pattern ALPHANUMERIC_PATTERN = Pattern.compile(".*[a-zA-Z0-9].*");

    private final int maxExtractedChars;
    private final int timeoutSeconds;
    private final ExecutorService executor;

    public DocumentTextExtractor(
            @Value("${app.storage.documents-max-extracted-chars:2000000}") int maxExtractedChars,
            @Value("${app.storage.documents-extraction-timeout-seconds:30}") int timeoutSeconds
    ) {
        this.maxExtractedChars = maxExtractedChars;
        this.timeoutSeconds = timeoutSeconds;
        this.executor = Executors.newCachedThreadPool();
    }

    public ExtractionResult extractText(byte[] fileBytes, String contentType) {
        if (fileBytes == null || fileBytes.length == 0) {
            return ExtractionResult.failed("Document file is empty");
        }

        Future<ExtractionResult> future = executor.submit(() -> doExtract(fileBytes, contentType));
        try {
            return future.get(this.timeoutSeconds, TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            future.cancel(true);
            log.warn("Document text extraction timed out after {} seconds for contentType={}", timeoutSeconds, contentType);
            return ExtractionResult.failed("Document text extraction timed out after " + timeoutSeconds + " seconds");
        } catch (ExecutionException e) {
            Throwable cause = e.getCause() != null ? e.getCause() : e;
            log.error("Document text extraction failed: {}", cause.getMessage(), cause);
            return ExtractionResult.failed("Failed to extract document text: " + safeErrorMessage(cause));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return ExtractionResult.failed("Document text extraction was interrupted");
        }
    }

    private ExtractionResult doExtract(byte[] fileBytes, String contentType) {
        String rawText;
        try {
            rawText = switch (contentType) {
                case DocumentContentDetector.MIME_PDF -> extractPdf(fileBytes);
                case DocumentContentDetector.MIME_DOCX -> extractDocx(fileBytes);
                case DocumentContentDetector.MIME_PPTX -> extractPptx(fileBytes);
                default -> throw new IllegalArgumentException("Unsupported document MIME type for extraction: " + contentType);
            };
        } catch (Exception e) {
            log.warn("Failed to parse document with contentType {}: {}", contentType, e.getMessage());
            return ExtractionResult.failed(safeErrorMessage(e));
        }

        if (rawText == null) {
            return ExtractionResult.noText("No extractable text found. Scanned or image-only documents are not supported in this version.");
        }

        String normalized = normalizeText(rawText);

        // Meaningful text check: must contain at least some readable alphanumeric content
        if (normalized.length() < 10 || !containsMeaningfulContent(normalized)) {
            return ExtractionResult.noText("No extractable text found. Scanned or image-only documents are not supported in this version.");
        }

        // Cap extracted text length
        if (normalized.length() > this.maxExtractedChars) {
            String truncated = normalized.substring(0, this.maxExtractedChars);
            String message = "Extracted text was truncated to the maximum allowed limit of " + this.maxExtractedChars + " characters.";
            return ExtractionResult.extracted(truncated, message);
        }

        return ExtractionResult.extracted(normalized, null);
    }

    private String extractPdf(byte[] fileBytes) throws Exception {
        try (PDDocument document = Loader.loadPDF(fileBytes)) {
            if (document.isEncrypted()) {
                throw new IllegalStateException("Password-protected or encrypted PDF documents are not supported");
            }
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            return stripper.getText(document);
        }
    }

    private String extractDocx(byte[] fileBytes) throws Exception {
        try (ByteArrayInputStream in = new ByteArrayInputStream(fileBytes);
             XWPFDocument doc = new XWPFDocument(in);
             XWPFWordExtractor extractor = new XWPFWordExtractor(doc)) {
            return extractor.getText();
        }
    }

    private String extractPptx(byte[] fileBytes) throws Exception {
        try (ByteArrayInputStream in = new ByteArrayInputStream(fileBytes);
             XMLSlideShow ppt = new XMLSlideShow(in);
             SlideShowExtractor<?, ?> extractor = new SlideShowExtractor<>(ppt)) {
            return extractor.getText();
        }
    }

    public static String normalizeText(String rawText) {
        if (rawText == null) return "";
        // Replace excessive inline spaces and excessive newlines, trim ends
        String collapsedSpaces = EXCESSIVE_SPACES.matcher(rawText).replaceAll(" ");
        String collapsedNewlines = EXCESSIVE_NEWLINES.matcher(collapsedSpaces).replaceAll("\n\n");
        return collapsedNewlines.trim();
    }

    private static boolean containsMeaningfulContent(String text) {
        int alphanumericCount = 0;
        for (int i = 0; i < text.length(); i++) {
            if (Character.isLetterOrDigit(text.charAt(i))) {
                alphanumericCount++;
                if (alphanumericCount >= 5) {
                    return true;
                }
            }
        }
        return false;
    }

    private static String safeErrorMessage(Throwable e) {
        String msg = e.getMessage();
        if (msg == null || msg.isBlank()) {
            return "Corrupted, invalid or unreadable document file structure";
        }
        if (msg.contains("Password-protected") || msg.contains("encrypted")) {
            return "Password-protected or encrypted documents are not supported";
        }
        if (msg.contains("ZipBomb") || msg.contains("ratio")) {
            return "Document rejected: file exceeded decompression ratio limits";
        }
        return "Corrupted or unreadable document structure: " + msg;
    }
}
