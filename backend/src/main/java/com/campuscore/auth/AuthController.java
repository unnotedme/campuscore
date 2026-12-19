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

    public AuthController(AuthService auth, CurrentUser currentUser, AppUserRepository users) {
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

    @GetMapping("/me")
    public UserDto me() {
        return auth.me(currentUser.id());
    }

    /** Professors list (used by admins assigning instructors and by students starting chats). */
    @GetMapping("/professors")
    public List<UserDto> professors() {
        return users.findByRoleOrderByFullName(Role.PROFESSOR).stream()
                .map(u -> new UserDto(u.getId(), u.getEmail(), u.getFullName(), u.getRole(), u.getDepartment(), null))
                .toList();
    }

    @ExceptionHandler(BadCredentialsException.class)
    ResponseEntity<ApiError> badCredentials(BadCredentialsException e) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(ApiError.of("BAD_CREDENTIALS", e.getMessage()));
    }
}
