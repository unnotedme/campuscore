package com.campuscore.catalog;

import jakarta.persistence.*;

@Entity
@Table(name = "academic_program")
public class AcademicProgram {
    public enum DegreeLevel { UNDERGRADUATE, GRADUATE, CERTIFICATE }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, unique = true)
    private String code;
    @Column(nullable = false)
    private String name;
    @Enumerated(EnumType.STRING)
    @Column(name = "degree_level", nullable = false)
    private DegreeLevel degreeLevel;
    @Column(name = "required_units", nullable = false)
    private int requiredUnits;
    @Column(nullable = false)
    private boolean active = true;

    protected AcademicProgram() {}

    public AcademicProgram(String code, String name, DegreeLevel degreeLevel, int requiredUnits) {
        this.code = code;
        this.name = name;
        this.degreeLevel = degreeLevel;
        this.requiredUnits = requiredUnits;
    }

    public Long getId() { return id; }
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public DegreeLevel getDegreeLevel() { return degreeLevel; }
    public void setDegreeLevel(DegreeLevel degreeLevel) { this.degreeLevel = degreeLevel; }
    public int getRequiredUnits() { return requiredUnits; }
    public void setRequiredUnits(int requiredUnits) { this.requiredUnits = requiredUnits; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
}
