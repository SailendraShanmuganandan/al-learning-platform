package com.allearning.backend.learning.document.storage;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.core.env.Environment;

import java.util.Arrays;

@Configuration
public class DocumentStorageConfig {

    private static final Logger log = LoggerFactory.getLogger(DocumentStorageConfig.class);

    private final Environment environment;

    @Value("${app.storage.type:${STORAGE_TYPE:local}}")
    private String storageType;

    @Value("${app.storage.documents-dir:${STORAGE_LOCAL_DIR:./uploads/documents}}")
    private String localDir;

    @Value("${s3.endpoint:${S3_ENDPOINT:}}")
    private String s3Endpoint;

    @Value("${s3.region:${S3_REGION:us-east-1}}")
    private String s3Region;

    @Value("${s3.bucket:${S3_BUCKET:}}")
    private String s3Bucket;

    @Value("${s3.access-key:${S3_ACCESS_KEY:}}")
    private String s3AccessKey;

    @Value("${s3.secret-key:${S3_SECRET_KEY:}}")
    private String s3SecretKey;

    public DocumentStorageConfig(Environment environment) {
        this.environment = environment;
    }

    @PostConstruct
    public void validateStorageConfig() {
        boolean isStaging = Arrays.asList(environment.getActiveProfiles()).contains("staging");
        if (isStaging && "local".equalsIgnoreCase(storageType.trim())) {
            log.warn("================================================================================");
            log.warn("WARNING: STORAGE_TYPE is set to 'local' in the STAGING environment.");
            log.warn("SRS Section 3.19 / BR-41: Chapter documents must NOT live on the application");
            log.warn("server in staging or production environments. Configure S3-compatible cloud storage");
            log.warn("(Cloudflare R2, Backblaze B2, AWS S3) via STORAGE_TYPE=s3 and S3_* environment variables.");
            log.warn("================================================================================");
        }
    }

    @Bean
    @Primary
    public DocumentStorage documentStorage(LocalDocumentStorage localStorage) {
        if ("s3".equalsIgnoreCase(storageType.trim())) {
            log.info("Initializing S3 document storage provider for bucket '{}' (endpoint: {})",
                    s3Bucket, (s3Endpoint != null && !s3Endpoint.isBlank()) ? s3Endpoint : "AWS default");
            return S3DocumentStorage.create(s3Endpoint, s3Region, s3Bucket, s3AccessKey, s3SecretKey);
        }

        log.info("Initializing local document storage provider under directory '{}'", localDir);
        return localStorage;
    }
}
