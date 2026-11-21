package com.allearning.backend.learning.document.service;

import org.apache.tika.Tika;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Set;

@Component
public class DocumentContentDetector {

    public static final String MIME_PDF = "application/pdf";
    public static final String MIME_DOCX = "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
    public static final String MIME_PPTX = "application/vnd.openxmlformats-officedocument.presentationml.presentation";

    private static final Set<String> ALLOWED_MIME_TYPES = Set.of(
            MIME_PDF,
            MIME_DOCX,
            MIME_PPTX
    );

    private final Tika tika = new Tika();

    /**
     * Inspects magic bytes and internal package structure using Apache Tika.
     * Crucially does NOT pass the client-supplied filename or Content-Type header
     * so that spoofed extensions (.exe or .txt renamed to .pdf) are reliably detected.
     */
    public String detectContentType(byte[] fileBytes) {
        if (fileBytes == null || fileBytes.length == 0) {
            throw new IllegalArgumentException("Cannot detect content type of empty byte stream");
        }
        try (ByteArrayInputStream in = new ByteArrayInputStream(fileBytes)) {
            return tika.detect(in);
        } catch (IOException e) {
            return "application/octet-stream";
        }
    }

    public boolean isAllowed(String detectedContentType) {
        if (detectedContentType == null) return false;
        return ALLOWED_MIME_TYPES.contains(detectedContentType.toLowerCase());
    }
}
