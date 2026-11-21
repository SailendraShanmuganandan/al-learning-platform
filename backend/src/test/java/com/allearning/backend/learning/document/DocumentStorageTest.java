package com.allearning.backend.learning.document;

import com.allearning.backend.learning.document.storage.LocalDocumentStorage;
import com.allearning.backend.learning.document.storage.S3DocumentStorage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class DocumentStorageTest {

    @TempDir
    Path tempDir;

    private LocalDocumentStorage localStorage;

    @BeforeEach
    void setUp() {
        localStorage = new LocalDocumentStorage(tempDir.toString());
    }

    @Test
    void localStorage_storesWithRandomUuidKey_andNeverUsesOriginalFilename() throws IOException {
        byte[] content = "Sample PDF content".getBytes(StandardCharsets.UTF_8);
        String storageKey = localStorage.store(new ByteArrayInputStream(content), "application/pdf", content.length);

        assertNotNull(storageKey);
        assertTrue(storageKey.startsWith("doc_"));
        assertTrue(storageKey.endsWith(".pdf"));
        // Key should not contain user filenames or path traversals
        assertFalse(storageKey.contains(".."));
        assertFalse(storageKey.contains("/"));
        assertFalse(storageKey.contains("\\"));

        // Content can be loaded back
        try (InputStream in = localStorage.load(storageKey)) {
            byte[] loaded = in.readAllBytes();
            assertArrayEquals(content, loaded);
        }

        // Delete works
        localStorage.delete(storageKey);
        assertThrows(IllegalArgumentException.class, () -> localStorage.load(storageKey));
    }

    @Test
    void localStorage_loadRejectsPathTraversal() {
        assertThrows(IllegalArgumentException.class, () -> localStorage.load("../outside.txt"));
        assertThrows(IllegalArgumentException.class, () -> localStorage.load("../../etc/passwd"));
    }

    @Test
    void s3Storage_storesAndLoadsViaS3Client() throws IOException {
        S3Client mockS3 = mock(S3Client.class);
        String bucket = "test-documents-bucket";
        S3DocumentStorage s3Storage = new S3DocumentStorage(mockS3, bucket);

        assertEquals("s3", s3Storage.getStorageType());
        assertEquals(bucket, s3Storage.getBucketName());

        byte[] content = "Cloud storage document data".getBytes(StandardCharsets.UTF_8);

        // Test store
        String storageKey = s3Storage.store(new ByteArrayInputStream(content), "application/pdf", content.length);
        assertNotNull(storageKey);
        assertTrue(storageKey.startsWith("doc_"));
        assertTrue(storageKey.endsWith(".pdf"));

        ArgumentCaptor<PutObjectRequest> putCaptor = ArgumentCaptor.forClass(PutObjectRequest.class);
        verify(mockS3).putObject(putCaptor.capture(), any(RequestBody.class));
        assertEquals(bucket, putCaptor.getValue().bucket());
        assertEquals(storageKey, putCaptor.getValue().key());
        assertEquals("application/pdf", putCaptor.getValue().contentType());

        // Test load
        GetObjectResponse getResponse = GetObjectResponse.builder().contentLength((long) content.length).build();
        ResponseInputStream<GetObjectResponse> s3Stream = new ResponseInputStream<>(
                getResponse,
                new ByteArrayInputStream(content)
        );
        when(mockS3.getObject(any(GetObjectRequest.class))).thenReturn(s3Stream);

        try (InputStream loaded = s3Storage.load(storageKey)) {
            assertArrayEquals(content, loaded.readAllBytes());
        }

        // Test delete
        s3Storage.delete(storageKey);
        ArgumentCaptor<DeleteObjectRequest> delCaptor = ArgumentCaptor.forClass(DeleteObjectRequest.class);
        verify(mockS3).deleteObject(delCaptor.capture());
        assertEquals(bucket, delCaptor.getValue().bucket());
        assertEquals(storageKey, delCaptor.getValue().key());
    }
}
