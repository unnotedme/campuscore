package com.campuscore.catalog;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

public final class CatalogDtos {
    private CatalogDtos() {}

    public record ProgramDto(Long id, String code, String name, AcademicProgram.DegreeLevel degreeLevel,
                             int requiredUnits, boolean active) {
        static ProgramDto of(AcademicProgram p) {
            return new ProgramDto(p.getId(), p.getCode(), p.getName(), p.getDegreeLevel(), p.getRequiredUnits(), p.isActive());
        }
    }

    public record ProgramRequest(@NotBlank @Size(max = 20) String code, @NotBlank String name,
                                 @NotNull AcademicProgram.DegreeLevel degreeLevel,
                                 @Positive int requiredUnits, boolean active) {}

    public record PrereqDto(Long courseId, String code, String title, String minGrade) {}

    public record CourseDto(Long id, String code, String title, String description, String department,
                            int units, boolean active, List<PrereqDto> prerequisites) {
        static CourseDto of(Course c) {
            return new CourseDto(c.getId(), c.getCode(), c.getTitle(), c.getDescription(), c.getDepartment(),
                    c.getUnits(), c.isActive(), c.getPrerequisites().stream()
                    .map(p -> new PrereqDto(p.getPrerequisite().getId(), p.getPrerequisite().getCode(),
                            p.getPrerequisite().getTitle(), p.getMinGrade()))
                    .toList());
        }
    }

    public record PrereqRequest(@NotNull Long courseId, @NotBlank String minGrade) {}

    public record CourseRequest(@NotBlank @Size(max = 20) String code, @NotBlank String title, String description,
                                @NotBlank String department, @Min(1) @Max(6) int units, boolean active,
                                List<@Valid PrereqRequest> prerequisites) {}

    public record TermDto(Long id, String code, String name, LocalDate startDate, LocalDate endDate,
                          LocalDate enrollmentOpen, LocalDate enrollmentClose, LocalDate dropDeadline,
                          boolean enrollmentOpenNow, boolean current) {}

    public record TermRequest(@NotBlank @Size(max = 10) String code, @NotBlank String name,
                              @NotNull LocalDate startDate, @NotNull LocalDate endDate,
                              @NotNull LocalDate enrollmentOpen, @NotNull LocalDate enrollmentClose,
                              @NotNull LocalDate dropDeadline) {}

    public record SectionDto(Long id, Long courseId, String courseCode, String courseTitle, String department,
                             int units, Long termId, String termCode, String sectionCode, String label,
                             Long instructorId, String instructorName, String meetingDays,
                             LocalTime startTime, LocalTime endTime, String room, int capacity,
                             int waitlistCapacity, ClassSection.Status status, long enrolled, long waitlisted) {}

    public record SectionRequest(@NotNull Long courseId, @NotNull Long termId, @NotBlank @Size(max = 10) String sectionCode,
                                 Long instructorId, @Pattern(regexp = "^[MTWRFSU]*$") String meetingDays,
                                 LocalTime startTime, LocalTime endTime, String room,
                                 @Positive int capacity, @PositiveOrZero int waitlistCapacity,
                                 ClassSection.Status status) {}
}
