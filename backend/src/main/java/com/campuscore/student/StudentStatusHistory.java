package com.campuscore.student;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "student_status_history")
public class StudentStatusHistory {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "student_id", nullable = false)
    private Long studentId;

    @Enumerated(EnumType.STRING)
    @Column(name = "from_status")
    private StudentStatus fromStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "to_status", nullable = false)
    private StudentStatus toStatus;

    private String reason;

    @Column(name = "changed_by")
    private Long changedBy;

    @Column(name = "changed_at", nullable = false)
    private Instant changedAt;

    protected StudentStatusHistory() {}

    public StudentStatusHistory(Long studentId, StudentStatus from, StudentStatus to, String reason,
                                Long changedBy, Instant changedAt) {
        this.studentId = studentId;
        this.fromStatus = from;
        this.toStatus = to;
        this.reason = reason;
        this.changedBy = changedBy;
        this.changedAt = changedAt;
    }

    public Long getId() { return id; }
    public Long getStudentId() { return studentId; }
    public StudentStatus getFromStatus() { return fromStatus; }
    public StudentStatus getToStatus() { return toStatus; }
    public String getReason() { return reason; }
    public Long getChangedBy() { return changedBy; }
    public Instant getChangedAt() { return changedAt; }
}
