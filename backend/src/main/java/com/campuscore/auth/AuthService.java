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
    private final AccountSecurity security;
    private final org.springframework.jdbc.core.simple.JdbcClient jdbc;
    private final AvatarService avatars;

    public AuthService(AppUserRepository users, StudentRepository students, StudentService studentService,
                       PasswordEncoder passwordEncoder, JwtService jwtService, AccountSecurity security,
                       org.springframework.jdbc.core.simple.JdbcClient jdbc, AvatarService avatars) {
        this.avatars = avatars;
        this.security = security;
        this.jdbc = jdbc;
        this.users = users;
        this.students = students;
        this.studentService = studentService;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    @Transactional(readOnly = true)
    public TokenResponse login(LoginRequest request) {
        AppUser user = users.findByEmailIgnoreCase(request.email().trim())
                .orElseThrow(() -> new BadCredentialsException("Invalid e-mail or password"));
        security.checkNotLocked(user.getId());                                  // SEC-02
        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            security.recordFailure(user.getId());
            throw new BadCredentialsException("Invalid e-mail or password");
        }
        security.recordSuccess(user.getId());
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

    /** I18N-01: the interface language is remembered per user. */
    @Transactional
    public UserDto setLanguage(long userId, String language) {
        if (!java.util.List.of("en", "es").contains(language)) throw new BusinessRuleException("I18N-01", "Supported languages: en, es");
        jdbc.sql("UPDATE app_user SET preferred_language = ? WHERE id = ?").params(language, userId).update();
        return me(userId);
    }

    /** SSO-02: the identity provider vouched for this person; link by subject, else by e-mail on first sign-in.
     * An e-mail the provider marks as unverified is never used for linking: whoever typed it in could take over the account. */
    @Transactional
    public java.util.Optional<TokenResponse> ssoLogin(String subject, String email, Boolean emailVerified) {
        java.util.Optional<Long> id = jdbc.sql("SELECT id FROM app_user WHERE sso_subject = ?").param(subject).query(Long.class).optional();
        if (id.isEmpty() && email != null && !Boolean.FALSE.equals(emailVerified)) {
            id = jdbc.sql("SELECT id FROM app_user WHERE lower(email) = lower(?) AND sso_subject IS NULL").param(email).query(Long.class).optional();
            id.ifPresent(uid -> jdbc.sql("UPDATE app_user SET sso_subject = ? WHERE id = ?").params(subject, uid).update());
        }
        return id.flatMap(users::findById).map(u -> new TokenResponse(jwtService.issue(u), toDto(u)));
    }

    @Transactional(readOnly = true)
    public UserDto me(long userId) {
        return toDto(users.findById(userId).orElseThrow(() -> new NotFoundException("User", userId)));
    }

    UserDto toDto(AppUser u) {
        Long studentId = u.getRole() == Role.STUDENT
                ? students.findByUserId(u.getId()).map(s -> s.getId()).orElse(null) : null;
        String language = u.getId() == null ? "en" : jdbc.sql("SELECT preferred_language FROM app_user WHERE id = ?")
                .param(u.getId()).query(String.class).optional().orElse("en");
        return new UserDto(u.getId(), u.getEmail(), u.getFullName(), u.getRole(), u.getDepartment(), studentId, language,
                u.getId() == null ? null : avatars.updatedAt(u.getId()));
    }
}
