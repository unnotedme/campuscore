package com.campuscore.catalog;

import jakarta.persistence.*;
import java.time.LocalDate;

@Entity
@Table(name = "term")
public class Term {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, unique = true)
    private String code;
    @Column(nullable = false)
    private String name;
    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;
    @Column(name = "end_date", nullable = false)
    private LocalDate endDate;
    @Column(name = "enrollment_open", nullable = false)
    private LocalDate enrollmentOpen;
    @Column(name = "enrollment_close", nullable = false)
    private LocalDate enrollmentClose;
    @Column(name = "drop_deadline", nullable = false)
    private LocalDate dropDeadline;

    protected Term() {}

    public Term(String code, String name, LocalDate startDate, LocalDate endDate,
                LocalDate enrollmentOpen, LocalDate enrollmentClose, LocalDate dropDeadline) {
        this.code = code;
        this.name = name;
        this.startDate = startDate;
        this.endDate = endDate;
        this.enrollmentOpen = enrollmentOpen;
        this.enrollmentClose = enrollmentClose;
        this.dropDeadline = dropDeadline;
    }

    /** ENR-03 */
    public boolean isEnrollmentOpenOn(LocalDate day) {
        return !day.isBefore(enrollmentOpen) && !day.isAfter(enrollmentClose);
    }

    /** ENR-10: dropping on the deadline day itself is still a clean drop. */
    public boolean isBeforeDropDeadline(LocalDate day) {
        return !day.isAfter(dropDeadline);
    }

    public boolean hasEndedBy(LocalDate day) {
        return day.isAfter(endDate);
    }

    public Long getId() { return id; }
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public LocalDate getStartDate() { return startDate; }
    public void setStartDate(LocalDate startDate) { this.startDate = startDate; }
    public LocalDate getEndDate() { return endDate; }
    public void setEndDate(LocalDate endDate) { this.endDate = endDate; }
    public LocalDate getEnrollmentOpen() { return enrollmentOpen; }
    public void setEnrollmentOpen(LocalDate enrollmentOpen) { this.enrollmentOpen = enrollmentOpen; }
    public LocalDate getEnrollmentClose() { return enrollmentClose; }
    public void setEnrollmentClose(LocalDate enrollmentClose) { this.enrollmentClose = enrollmentClose; }
    public LocalDate getDropDeadline() { return dropDeadline; }
    public void setDropDeadline(LocalDate dropDeadline) { this.dropDeadline = dropDeadline; }
}
