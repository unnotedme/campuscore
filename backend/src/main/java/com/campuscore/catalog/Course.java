package com.campuscore.catalog;

import jakarta.persistence.*;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "course")
public class Course {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, unique = true)
    private String code;
    @Column(nullable = false)
    private String title;
    private String description;
    @Column(nullable = false)
    private String department;
    @Column(nullable = false)
    private int units;
    @Column(nullable = false)
    private boolean active = true;

    @OneToMany(mappedBy = "course", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    private List<CoursePrerequisite> prerequisites = new ArrayList<>();

    protected Course() {}

    public Course(String code, String title, String department, int units) {
        this.code = code;
        this.title = title;
        this.department = department;
        this.units = units;
    }

    public Long getId() { return id; }
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public String getDepartment() { return department; }
    public void setDepartment(String department) { this.department = department; }
    public int getUnits() { return units; }
    public void setUnits(int units) { this.units = units; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public List<CoursePrerequisite> getPrerequisites() { return prerequisites; }
}
