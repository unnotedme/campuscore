package com.campuscore.storage;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

class FileStorageTest {
    private final List<String> deleted = new ArrayList<>();
    private final FileStorage storage = new FileStorage() {
        public boolean external() { return true; }
        public void put(String key, byte[] data, String contentType) { }
        public byte[] get(String key) { return new byte[0]; }
        public void delete(String key) { deleted.add(key); }
    };

    @AfterEach
    void clear() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) TransactionSynchronizationManager.clearSynchronization();
    }

    @Test
    @DisplayName("FIL-01: a replaced file is deleted only after the transaction commits")
    void waitsForCommit() {
        TransactionSynchronizationManager.initSynchronization();
        storage.deleteAfterCommit("old");
        assertThat(deleted).isEmpty();
        TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
        assertThat(deleted).containsExactly("old");
    }

    @Test
    @DisplayName("FIL-01: without a transaction it deletes at once, and ignores a missing key")
    void withoutTransaction() {
        storage.deleteAfterCommit(null);
        storage.deleteAfterCommit("old");
        assertThat(deleted).containsExactly("old");
    }
}
