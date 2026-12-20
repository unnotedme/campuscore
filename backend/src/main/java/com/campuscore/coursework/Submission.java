package com.campuscore.coursework;

import com.campuscore.student.Student;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "submission")
public class Submission {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(optional = false)
    @JoinColumn(name = "assignment_id")
    private Assignment assignment;
    @ManyToOne(optional = false)
    @JoinColumn(name = "student_id")
    private Student student;
    private String content;
    @Column(name = "file_name")
    private String fileName;
    @Column(name = "content_type")
    private String contentType;
    private byte[] data;
    @Column(name = "storage_key")
    private String storageKey;
    @Column(name = "submitted_at", nullable = false)
    private Instant submittedAt;
    @Column(nullable = false)
    private boolean late;
    private BigDecimal score;
    private String feedback;
    @Column(name = "graded_at")
    private Instant gradedAt;

    protected Submission() {}

    public Submission(Assignment assignment, Student student) {
        this.assignment = assignment;
        this.student = student;
    }

    /** CWK-03: (re)submit; lateness is judged against the due date at submission time. */
    public void submit(String content, String fileName, String contentType, byte[] data, Instant now) {
        this.content = content;
        if (data != null) {
            this.fileName = fileName;
            this.contentType = contentType;
            this.data = data;
            this.storageKey = null;
        }
        this.submittedAt = now;
        this.late = now.isAfter(assignment.getDueAt());
    }

    public void grade(BigDecimal score, String feedback, Instant now) {
        this.score = score;
        this.feedback = feedback;
        this.gradedAt = now;
    }

    public boolean isGraded() { return gradedAt != null; }

    public Long getId() { return id; }
    public Assignment getAssignment() { return assignment; }
    public Student getStudent() { return student; }
    public String getContent() { return content; }
    public String getFileName() { return fileName; }
    public String getContentType() { return contentType; }
    public byte[] getData() { return data; }
    public String getStorageKey() { return storageKey; }
    public boolean hasFile() { return data != null || storageKey != null; }

    /** FIL-01: the bytes now live in external storage under this key. */
    public void movedToStorage(String key) {
        this.storageKey = key;
        this.data = null;
    }
    public Instant getSubmittedAt() { return submittedAt; }
    public boolean isLate() { return late; }
    public BigDecimal getScore() { return score; }
    public String getFeedback() { return feedback; }
    public Instant getGradedAt() { return gradedAt; }
}
