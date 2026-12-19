package com.campuscore.common;

import java.time.Instant;
import java.util.List;

/** Uniform error body (NFR-05). */
public record ApiError(String code, String message, List<RuleViolation> violations, Instant timestamp) {
    public static ApiError of(String code, String message) {
        return new ApiError(code, message, List.of(), Instant.now());
    }
}
