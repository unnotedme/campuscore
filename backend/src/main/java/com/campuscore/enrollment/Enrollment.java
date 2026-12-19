package com.campuscore.enrollment;

import com.campuscore.catalog.ClassSection;
import com.campuscore.student.Student;
import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "enrollment")
public class Enrollment {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "student_id")
    private Student student;

    @ManyToOne(optional = false)
    @JoinColumn(name = "section_id")
    private ClassSection section;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private EnrollmentStatus status;

    @Column(name = "waitlist_position")
    private Integer waitlistPosition;

    private String grade;

    @Column(name = "grade_posted_at")
    private Instant gradePostedAt;

    @Column(name = "enrolled_at", nullable = false)
    private Instant enrolledAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Enrollment() {}

    public Enrollment(Student student, ClassSection section, EnrollmentStatus status, Integer waitlistPosition, Instant now) {
        this.student = student;
        this.section = section;
        this.status = status;
        this.waitlistPosition = waitlistPosition;
        this.enrolledAt = now;
        this.updatedAt = now;
    }

    public void enroll(Instant now) {
        this.status = EnrollmentStatus.ENROLLED;
        this.waitlistPosition = null;
        this.updatedAt = now;
    }

    public void drop(String withdrawalGrade, Instant now) {
        this.status = EnrollmentStatus.DROPPED;
        this.waitlistPosition = null;
        this.grade = withdrawalGrade;
        this.gradePostedAt = withdrawalGrade == null ? null : now;
        this.updatedAt = now;
    }

    public void complete(String grade, Instant now) {
        this.status = EnrollmentStatus.COMPLETED;
        this.grade = grade;
        this.gradePostedAt = now;
        this.updatedAt = now;
    }

    public boolean isActive() {
        return status == EnrollmentStatus.ENROLLED || status == EnrollmentStatus.WAITLISTED;
    }

    public Long getId() { return id; }
    public Student getStudent() { return student; }
    public ClassSection getSection() { return section; }
    public EnrollmentStatus getStatus() { return status; }
    public Integer getWaitlistPosition() { return waitlistPosition; }
    public void setWaitlistPosition(Integer waitlistPosition) { this.waitlistPosition = waitlistPosition; }
    public String getGrade() { return grade; }
    public Instant getGradePostedAt() { return gradePostedAt; }
    public Instant getEnrolledAt() { return enrolledAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
