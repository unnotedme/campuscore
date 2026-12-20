package com.campuscore.coursework;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "course_material")
public class CourseMaterial {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "section_id", nullable = false)
    private Long sectionId;
    @Column(nullable = false)
    private String title;
    private String description;
    @Column(name = "file_name")
    private String fileName;
    @Column(name = "content_type")
    private String contentType;
    @Column(name = "size_bytes")
    private Long sizeBytes;
    private byte[] data;
    @Column(name = "storage_key")
    private String storageKey;
    @Column(name = "uploaded_by", nullable = false)
    private Long uploadedBy;
    @Column(name = "uploaded_at", nullable = false)
    private Instant uploadedAt;

    protected CourseMaterial() {}

    public CourseMaterial(Long sectionId, String title, String description, String fileName, String contentType,
                          byte[] data, Long uploadedBy, Instant uploadedAt) {
        this.sectionId = sectionId;
        this.title = title;
        this.description = description;
        this.fileName = fileName;
        this.contentType = contentType;
        this.data = data;
        this.sizeBytes = data == null ? null : (long) data.length;
        this.uploadedBy = uploadedBy;
        this.uploadedAt = uploadedAt;
    }

    public Long getId() { return id; }
    public Long getSectionId() { return sectionId; }
    public String getTitle() { return title; }
    public String getDescription() { return description; }
    public String getFileName() { return fileName; }
    public String getContentType() { return contentType; }
    public Long getSizeBytes() { return sizeBytes; }
    public byte[] getData() { return data; }
    public String getStorageKey() { return storageKey; }
    public boolean hasFile() { return data != null || storageKey != null; }

    /** FIL-01: the bytes now live in external storage under this key. */
    public void movedToStorage(String key) {
        this.storageKey = key;
        this.data = null;
    }
    public Long getUploadedBy() { return uploadedBy; }
    public Instant getUploadedAt() { return uploadedAt; }
}
