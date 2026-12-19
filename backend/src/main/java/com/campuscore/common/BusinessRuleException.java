package com.campuscore.common;

import java.util.List;

/** A request that is well-formed but breaks a business rule. Mapped to HTTP 422. */
public class BusinessRuleException extends RuntimeException {
    private final String code;
    private final List<RuleViolation> violations;

    public BusinessRuleException(String code, String message) {
        this(code, message, List.of(new RuleViolation(code, message)));
    }

    public BusinessRuleException(String code, String message, List<RuleViolation> violations) {
        super(message);
        this.code = code;
        this.violations = List.copyOf(violations);
    }

    public String getCode() { return code; }
    public List<RuleViolation> getViolations() { return violations; }
}
