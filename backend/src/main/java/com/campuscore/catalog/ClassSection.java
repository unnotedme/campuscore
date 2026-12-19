package com.campuscore.catalog;

import com.campuscore.auth.AppUser;
import jakarta.persistence.*;
import java.time.LocalTime;

@Entity
@Table(name = "class_section")
public class ClassSection {
    public enum Status { OPEN, CLOSED, CANCELLED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "course_id")
    private Course course;

    @ManyToOne(optional = false)
    @JoinColumn(name = "term_id")
    private Term term;

    @Column(name = "section_code", nullable = false)
    private String sectionCode;

    @ManyToOne
    @JoinColumn(name = "instructor_id")
    private AppUser instructor;

    @Column(name = "meeting_days")
    private String meetingDays;
    @Column(name = "start_time")
    private LocalTime startTime;
    @Column(name = "end_time")
    private LocalTime endTime;
    private String room;
    @Column(nullable = false)
    private int capacity;
    @Column(name = "waitlist_capacity", nullable = false)
    private int waitlistCapacity;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status = Status.OPEN;

    protected ClassSection() {}

    public ClassSection(Course course, Term term, String sectionCode, int capacity, int waitlistCapacity) {
        this.course = course;
        this.term = term;
        this.sectionCode = sectionCode;
        this.capacity = capacity;
        this.waitlistCapacity = waitlistCapacity;
    }

    /** ENR-07: two sections clash if they share a meeting day and their time ranges overlap. */
    public boolean overlaps(ClassSection other) {
        if (meetingDays == null || other.meetingDays == null || startTime == null || other.startTime == null) {
            return false;
        }
        boolean sharesDay = meetingDays.chars().anyMatch(d -> other.meetingDays.indexOf(d) >= 0);
        return sharesDay && startTime.isBefore(other.endTime) && other.startTime.isBefore(endTime);
    }

    public String label() {
        return course.getCode() + "-" + sectionCode;
    }

    public boolean isTaughtBy(long userId) {
        return instructor != null && instructor.getId() == userId;
    }

    public Long getId() { return id; }
    public Course getCourse() { return course; }
    public void setCourse(Course course) { this.course = course; }
    public Term getTerm() { return term; }
    public void setTerm(Term term) { this.term = term; }
    public String getSectionCode() { return sectionCode; }
    public void setSectionCode(String sectionCode) { this.sectionCode = sectionCode; }
    public AppUser getInstructor() { return instructor; }
    public void setInstructor(AppUser instructor) { this.instructor = instructor; }
    public String getMeetingDays() { return meetingDays; }
    public void setMeetingDays(String meetingDays) { this.meetingDays = meetingDays; }
    public LocalTime getStartTime() { return startTime; }
    public void setStartTime(LocalTime startTime) { this.startTime = startTime; }
    public LocalTime getEndTime() { return endTime; }
    public void setEndTime(LocalTime endTime) { this.endTime = endTime; }
    public String getRoom() { return room; }
    public void setRoom(String room) { this.room = room; }
    public int getCapacity() { return capacity; }
    public void setCapacity(int capacity) { this.capacity = capacity; }
    public int getWaitlistCapacity() { return waitlistCapacity; }
    public void setWaitlistCapacity(int waitlistCapacity) { this.waitlistCapacity = waitlistCapacity; }
    public Status getStatus() { return status; }
    public void setStatus(Status status) { this.status = status; }
}
