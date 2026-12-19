package com.campuscore.grades;

import jakarta.persistence.*;
import java.math.BigDecimal;

/** GRD-01: one row of the configurable grade scale. */
@Entity
@Table(name = "grade_scale")
public class GradeScale {
    @Id
    private String letter;
    @Column(nullable = false)
    private BigDecimal points;
    @Column(name = "counts_in_gpa", nullable = false)
    private boolean countsInGpa;
    @Column(nullable = false)
    private boolean passing;
    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    protected GradeScale() {}

    public GradeScale(String letter, BigDecimal points, boolean countsInGpa, boolean passing, int sortOrder) {
        this.letter = letter;
        this.points = points;
        this.countsInGpa = countsInGpa;
        this.passing = passing;
        this.sortOrder = sortOrder;
    }

    /** True if this grade satisfies a requirement of at least {@code minimum}. */
    public boolean meets(GradeScale minimum) {
        return passing && points.compareTo(minimum.points) >= 0;
    }

    public String getLetter() { return letter; }
    public BigDecimal getPoints() { return points; }
    public boolean isCountsInGpa() { return countsInGpa; }
    public boolean isPassing() { return passing; }
    public int getSortOrder() { return sortOrder; }
}
