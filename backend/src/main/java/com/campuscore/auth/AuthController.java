package com.campuscore.auth;

import com.campuscore.auth.AuthDtos.*;
import com.campuscore.common.ApiError;
import com.campuscore.common.CurrentUser;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final AuthService auth;
    private final CurrentUser currentUser;
    private final AppUserRepository users;
    private final AccountSecurity security;
    private final SsoProperties sso;

    public AuthController(AuthService auth, CurrentUser currentUser, AppUserRepository users, AccountSecurity security,
                          SsoProperties sso) {
        this.security = security;
        this.sso = sso;
        this.auth = auth;
        this.currentUser = currentUser;
        this.users = users;
    }

    @PostMapping("/login")
    public TokenResponse login(@Valid @RequestBody LoginRequest request) {
        return auth.login(request);
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public TokenResponse register(@Valid @RequestBody RegisterRequest request) {
        return auth.register(request);
    }

    /** SEC-01: always 202, whether or not the address has an account. */
    @PostMapping("/forgot-password")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void forgot(@Valid @RequestBody ForgotPasswordRequest request) {
        security.requestReset(request.email());
    }

    @PostMapping("/reset-password")
    public void reset(@Valid @RequestBody ResetPasswordRequest request) {
        security.reset(request.token(), request.password());
    }

    /** SSO-01: tells the sign-in page whether to offer single sign-on. */
    @GetMapping("/sso")
    public java.util.Map<String, Object> ssoInfo() {
        return sso.enabled()
                ? java.util.Map.of("enabled", true, "label", sso.label(), "loginUrl", "/oauth2/authorization/" + sso.registrationId())
                : java.util.Map.of("enabled", false);
    }

    @PutMapping("/me/language")
    public UserDto language(@Valid @RequestBody LanguageRequest request) {
        return auth.setLanguage(currentUser.id(), request.language());
    }

    @GetMapping("/me")
    public UserDto me() {
        return auth.me(currentUser.id());
    }

    /** Professors list (used by admins assigning instructors and by students starting chats). */
    @GetMapping("/professors")
    public List<UserDto> professors() {
        return users.findByRoleOrderByFullName(Role.PROFESSOR).stream()
                .map(u -> new UserDto(u.getId(), u.getEmail(), u.getFullName(), u.getRole(), u.getDepartment(), null, null))
                .toList();
    }

    @ExceptionHandler(org.springframework.security.authentication.LockedException.class)
    ResponseEntity<ApiError> locked(org.springframework.security.authentication.LockedException e) {
        return ResponseEntity.status(HttpStatus.LOCKED).body(ApiError.of("ACCOUNT_LOCKED", e.getMessage()));
    }

    @ExceptionHandler(BadCredentialsException.class)
    ResponseEntity<ApiError> badCredentials(BadCredentialsException e) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(ApiError.of("BAD_CREDENTIALS", e.getMessage()));
    }
}
