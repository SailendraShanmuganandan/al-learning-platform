package com.allearning.backend.learning.document.storage;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3ClientBuilder;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import java.io.InputStream;
import java.net.URI;
import java.util.UUID;

public class S3DocumentStorage implements DocumentStorage {

    private static final Logger log = LoggerFactory.getLogger(S3DocumentStorage.class);

    private final S3Client s3Client;
    private final String bucketName;

    public S3DocumentStorage(S3Client s3Client, String bucketName) {
        this.s3Client = s3Client;
        this.bucketName = bucketName;
    }

    public static S3DocumentStorage create(
            String endpoint,
            String region,
            String bucket,
            String accessKey,
            String secretKey
    ) {
        if (bucket == null || bucket.isBlank()) {
            throw new IllegalStateException("S3 bucket name must be configured when STORAGE_TYPE=s3");
        }

        Region s3Region = Region.of((region != null && !region.isBlank()) ? region : "us-east-1");
        S3ClientBuilder builder = S3Client.builder().region(s3Region);

        if (endpoint != null && !endpoint.isBlank()) {
            builder.endpointOverride(URI.create(endpoint))
                    .forcePathStyle(true);
        }

        if (accessKey != null && !accessKey.isBlank() && secretKey != null && !secretKey.isBlank()) {
            builder.credentialsProvider(StaticCredentialsProvider.create(
                    AwsBasicCredentials.create(accessKey, secretKey)
            ));
        }

        return new S3DocumentStorage(builder.build(), bucket);
    }

    @Override
    public String store(InputStream inputStream, String contentType, long sizeBytes) {
        String ext = LocalDocumentStorage.extensionForContentType(contentType);
        String storageKey = "doc_" + UUID.randomUUID() + ext;

        try {
            PutObjectRequest putReq = PutObjectRequest.builder()
                    .bucket(this.bucketName)
                    .key(storageKey)
                    .contentType(contentType)
                    .contentLength(sizeBytes)
                    .build();

            s3Client.putObject(putReq, RequestBody.fromInputStream(inputStream, sizeBytes));
            return storageKey;
        } catch (Exception e) {
            log.error("Failed to store document to S3 bucket {}", this.bucketName, e);
            throw new RuntimeException("Failed to upload document to cloud storage", e);
        }
    }

    @Override
    public InputStream load(String storageKey) {
        try {
            GetObjectRequest getReq = GetObjectRequest.builder()
                    .bucket(this.bucketName)
                    .key(storageKey)
                    .build();

            return s3Client.getObject(getReq);
        } catch (Exception e) {
            log.error("Failed to load document {} from S3 bucket {}", storageKey, this.bucketName, e);
            throw new RuntimeException("Failed to load document from cloud storage: " + storageKey, e);
        }
    }

    @Override
    public void delete(String storageKey) {
        if (storageKey == null || storageKey.isBlank()) return;
        try {
            DeleteObjectRequest delReq = DeleteObjectRequest.builder()
                    .bucket(this.bucketName)
                    .key(storageKey)
                    .build();

            s3Client.deleteObject(delReq);
        } catch (Exception e) {
            log.error("Failed to delete document {} from S3 bucket {}", storageKey, this.bucketName, e);
        }
    }

    @Override
    public String getStorageType() {
        return "s3";
    }

    public String getBucketName() {
        return bucketName;
    }
}
