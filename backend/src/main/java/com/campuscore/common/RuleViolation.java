package com.campuscore.common;

/** One violated business rule, identified by its requirement ID (e.g. "ENR-06"). */
public record RuleViolation(String rule, String message) {}
