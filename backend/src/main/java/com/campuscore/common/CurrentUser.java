package com.campuscore.common;

import com.campuscore.auth.Role;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

/** Reads the authenticated user's id and role from the JWT of the current request. */
@Component
public class CurrentUser {

    public long id() {
        return Long.parseLong(jwt().getSubject());
    }

    public Role role() {
        return Role.valueOf(jwt().getClaimAsString("role"));
    }

    public boolean isAdmin() { return role() == Role.ADMIN; }
    public boolean isProfessor() { return role() == Role.PROFESSOR; }
    public boolean isStudent() { return role() == Role.STUDENT; }

    private Jwt jwt() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof Jwt jwt)) {
            throw new ForbiddenException("Not authenticated");
        }
        return jwt;
    }
}
