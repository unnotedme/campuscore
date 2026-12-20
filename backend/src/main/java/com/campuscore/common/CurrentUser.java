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
    public boolean isAdvisor() { return role() == Role.ADVISOR; }

    /** The caller's user id, or null when the request is not authenticated (used by the audit hook). */
    public Long idOrNull() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getPrincipal() instanceof Jwt jwt ? Long.valueOf(jwt.getSubject()) : null;
    }

    private Jwt jwt() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof Jwt jwt)) {
            throw new ForbiddenException("Not authenticated");
        }
        return jwt;
    }
}
