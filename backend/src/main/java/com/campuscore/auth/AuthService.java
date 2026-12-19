package com.campuscore.auth;

import com.campuscore.auth.AuthDtos.*;
import com.campuscore.common.BusinessRuleException;
import com.campuscore.common.NotFoundException;
import com.campuscore.student.StudentRepository;
import com.campuscore.student.StudentService;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {
    private final AppUserRepository users;
    private final StudentRepository students;
    private final StudentService studentService;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public AuthService(AppUserRepository users, StudentRepository students, StudentService studentService,
                       PasswordEncoder passwordEncoder, JwtService jwtService) {
        this.users = users;
        this.students = students;
        this.studentService = studentService;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    @Transactional(readOnly = true)
    public TokenResponse login(LoginRequest request) {
        AppUser user = users.findByEmailIgnoreCase(request.email().trim())
                .filter(u -> passwordEncoder.matches(request.password(), u.getPasswordHash()))
                .orElseThrow(() -> new BadCredentialsException("Invalid e-mail or password"));
        return new TokenResponse(jwtService.issue(user), toDto(user));
    }

    /** REG-01: self-registration creates a STUDENT user and an APPLICANT student record. */
    @Transactional
    public TokenResponse register(RegisterRequest request) {
        String email = request.email().trim().toLowerCase();
        if (users.existsByEmailIgnoreCase(email)) {
            throw new BusinessRuleException("REG-02", "An account with this e-mail already exists");
        }
        AppUser user = users.save(new AppUser(email, passwordEncoder.encode(request.password()),
                request.fullName().trim(), Role.STUDENT));
        studentService.createApplicant(user, request.dateOfBirth(), request.programId());
        return new TokenResponse(jwtService.issue(user), toDto(user));
    }

    @Transactional(readOnly = true)
    public UserDto me(long userId) {
        return toDto(users.findById(userId).orElseThrow(() -> new NotFoundException("User", userId)));
    }

    UserDto toDto(AppUser u) {
        Long studentId = u.getRole() == Role.STUDENT
                ? students.findByUserId(u.getId()).map(s -> s.getId()).orElse(null) : null;
        return new UserDto(u.getId(), u.getEmail(), u.getFullName(), u.getRole(), u.getDepartment(), studentId);
    }
}
