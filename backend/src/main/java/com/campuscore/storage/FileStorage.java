package com.campuscore.storage;

import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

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

    /** Deletes once the current transaction commits, so a rollback never leaves a row pointing at a missing file. */
    default void deleteAfterCommit(String key) {
        if (key == null) return;
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            delete(key);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCommit() { delete(key); }
        });
    }
}
