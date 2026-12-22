package com.campuscore.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public final class AuthDtos {
    private AuthDtos() {}

    public record LoginRequest(@NotBlank @Email String email, @NotBlank String password) {}

    public record RegisterRequest(
            @NotBlank @Size(max = 150) String fullName,
            @NotBlank @Email String email,
            @NotBlank @Size(min = 8, message = "must be at least 8 characters") String password,
            @Past LocalDate dateOfBirth,
            Long programId) {}

    public record UserDto(Long id, String email, String fullName, Role role, String department, Long studentId, String language,
                          java.time.Instant avatarUpdatedAt) {}

    public record ForgotPasswordRequest(@NotBlank @Email String email) {}

    public record ResetPasswordRequest(@NotBlank String token, @NotBlank @Size(min = 8, message = "must be at least 8 characters") String password) {}

    public record LanguageRequest(@NotBlank String language) {}

    public record TokenResponse(String token, UserDto user) {}
}
