package com.allearning.backend.learning.document.storage;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.*;
import java.util.UUID;

@Component
public class LocalDocumentStorage implements DocumentStorage {

    private static final Logger log = LoggerFactory.getLogger(LocalDocumentStorage.class);

    private final Path rootDir;

    public LocalDocumentStorage(
            @Value("${app.storage.documents-dir:./uploads/documents}") String storageDir
    ) {
        this.rootDir = Paths.get(storageDir).toAbsolutePath().normalize();
        try {
            Files.createDirectories(this.rootDir);
        } catch (IOException e) {
            log.error("Failed to initialize local documents directory: {}", this.rootDir, e);
            throw new IllegalStateException("Could not initialize local document storage directory", e);
        }
    }

    @Override
    public String store(InputStream inputStream, String contentType, long sizeBytes) {
        String ext = extensionForContentType(contentType);
        String storageKey = "doc_" + UUID.randomUUID() + ext;
        Path destination = this.rootDir.resolve(storageKey).normalize();

        if (!destination.startsWith(this.rootDir)) {
            throw new SecurityException("Invalid storage path generated");
        }

        try {
            Files.copy(inputStream, destination, StandardCopyOption.REPLACE_EXISTING);
            return storageKey;
        } catch (IOException e) {
            log.error("Failed to store document under key {}", storageKey, e);
            throw new RuntimeException("Failed to save document to local storage", e);
        }
    }

    @Override
    public InputStream load(String storageKey) {
        Path target = this.rootDir.resolve(storageKey).normalize();
        if (!target.startsWith(this.rootDir) || !Files.exists(target)) {
            throw new IllegalArgumentException("Document not found in storage: " + storageKey);
        }
        try {
            return Files.newInputStream(target);
        } catch (IOException e) {
            log.error("Failed to read document under key {}", storageKey, e);
            throw new RuntimeException("Failed to read document from local storage", e);
        }
    }

    @Override
    public void delete(String storageKey) {
        if (storageKey == null || storageKey.isBlank()) {
            return;
        }
        Path target = this.rootDir.resolve(storageKey).normalize();
        if (!target.startsWith(this.rootDir)) {
            log.warn("Path traversal attempt in storageKey delete: {}", storageKey);
            return;
        }
        try {
            Files.deleteIfExists(target);
        } catch (IOException e) {
            log.error("Failed to delete document file {}", storageKey, e);
        }
    }

    @Override
    public String getStorageType() {
        return "local";
    }

    public Path getRootDir() {
        return rootDir;
    }

    public static String extensionForContentType(String contentType) {
        if (contentType == null) return ".bin";
        return switch (contentType.toLowerCase()) {
            case "application/pdf" -> ".pdf";
            case "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> ".docx";
            case "application/vnd.openxmlformats-officedocument.presentationml.presentation" -> ".pptx";
            default -> ".bin";
        };
    }
}
