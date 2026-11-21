package com.allearning.backend.learning.document.storage;

import java.io.InputStream;

public interface DocumentStorage {

    /**
     * Stores document binary stream under a random UUID-based key.
     * Never trusts or uses original file names for storage keys.
     *
     * @param inputStream document content stream
     * @param contentType verified MIME content type
     * @param sizeBytes file size in bytes
     * @return the unique storageKey
     */
    String store(InputStream inputStream, String contentType, long sizeBytes);

    /**
     * Loads the stored document content as an InputStream.
     *
     * @param storageKey unique storage key
     * @return content stream
     */
    InputStream load(String storageKey);

    /**
     * Deletes the stored document by storage key.
     *
     * @param storageKey unique storage key
     */
    void delete(String storageKey);

    /**
     * Returns the storage provider type identifier ("local" or "s3").
     */
    String getStorageType();
}
