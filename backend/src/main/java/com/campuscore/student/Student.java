package com.campuscore.student;

import com.campuscore.auth.AppUser;
import com.campuscore.catalog.AcademicProgram;
import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "student")
public class Student {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(optional = false)
    @JoinColumn(name = "user_id", unique = true)
    private AppUser user;

    @Column(name = "student_number", nullable = false, unique = true)
    private String studentNumber;

    @Column(name = "date_of_birth")
    private LocalDate dateOfBirth;

    private String phone;
    private String address;

    @ManyToOne
    @JoinColumn(name = "program_id")
    private AcademicProgram program;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private StudentStatus status = StudentStatus.APPLICANT;

    @Column(name = "admitted_on")
    private LocalDate admittedOn;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @Column(name = "advisor_id")
    private Long advisorId;

    protected Student() {}

    public Student(AppUser user, String studentNumber) {
        this.user = user;
        this.studentNumber = studentNumber;
    }

    @PreUpdate
    void touch() { this.updatedAt = Instant.now(); }

    public Long getAdvisorId() { return advisorId; }
    public Long getId() { return id; }
    public AppUser getUser() { return user; }
    public String getStudentNumber() { return studentNumber; }
    public LocalDate getDateOfBirth() { return dateOfBirth; }
    public void setDateOfBirth(LocalDate dateOfBirth) { this.dateOfBirth = dateOfBirth; }
    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }
    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }
    public AcademicProgram getProgram() { return program; }
    public void setProgram(AcademicProgram program) { this.program = program; }
    public StudentStatus getStatus() { return status; }
    public void setStatus(StudentStatus status) { this.status = status; }
    public LocalDate getAdmittedOn() { return admittedOn; }
    public void setAdmittedOn(LocalDate admittedOn) { this.admittedOn = admittedOn; }
    public Instant getUpdatedAt() { return updatedAt; }
}
