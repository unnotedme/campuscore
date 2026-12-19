package com.campuscore.student;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public final class StudentDtos {
    private StudentDtos() {}

    public record StudentDto(Long id, String studentNumber, Long userId, String fullName, String email,
                             LocalDate dateOfBirth, String phone, String address,
                             Long programId, String programCode, String programName,
                             StudentStatus status, LocalDate admittedOn,
                             BigDecimal gpa, Integer unitsEarned) {}

    /** REG-04: what a student may change about themself. */
    public record UpdateContactRequest(@Size(max = 30) String phone, @Size(max = 255) String address) {}

    /** Admin-side edits. */
    public record AdminUpdateRequest(@Size(max = 150) String fullName, @Past LocalDate dateOfBirth,
                                     @Size(max = 30) String phone, @Size(max = 255) String address, Long programId) {}

    public record AdminCreateRequest(@NotBlank String fullName, @NotBlank @Email String email,
                                     @NotBlank @Size(min = 8) String initialPassword,
                                     @Past LocalDate dateOfBirth, Long programId) {}

    public record ChangeStatusRequest(@NotNull StudentStatus status, @NotBlank @Size(max = 255) String reason) {}

    public record StatusHistoryDto(StudentStatus fromStatus, StudentStatus toStatus, String reason,
                                   String changedBy, Instant changedAt) {}
}
