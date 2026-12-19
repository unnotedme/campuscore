package com.campuscore.catalog;

import jakarta.persistence.*;

@Entity
@Table(name = "course_prerequisite")
public class CoursePrerequisite {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "course_id")
    private Course course;

    @ManyToOne(optional = false)
    @JoinColumn(name = "prerequisite_id")
    private Course prerequisite;

    @Column(name = "min_grade", nullable = false)
    private String minGrade = "D";

    protected CoursePrerequisite() {}

    public CoursePrerequisite(Course course, Course prerequisite, String minGrade) {
        this.course = course;
        this.prerequisite = prerequisite;
        this.minGrade = minGrade;
    }

    public Long getId() { return id; }
    public Course getCourse() { return course; }
    public Course getPrerequisite() { return prerequisite; }
    public String getMinGrade() { return minGrade; }
}
