package com.campuscore.storage;

/**
 * FIL-01: where uploaded files live. The default keeps them in PostgreSQL (BYTEA); the filesystem and S3
 * implementations keep only a key in the database. Pick one with campuscore.storage.type = db | filesystem | s3.
 */
public interface FileStorage {
    /** False for the database store, which keeps bytes in the row itself. */
    boolean external();

    void put(String key, byte[] data, String contentType);

    byte[] get(String key);

    void delete(String key);
}
