package com.campuscore.student;

import java.util.EnumSet;
import java.util.Set;

/** STS-01 / STS-02: student lifecycle and the allowed transitions between states. */
public enum StudentStatus {
    APPLICANT, ACTIVE, ON_LEAVE, PROBATION, SUSPENDED, WITHDRAWN, GRADUATED;

    public Set<StudentStatus> allowedNext() {
        return switch (this) {
            case APPLICANT -> EnumSet.of(ACTIVE, WITHDRAWN);
            case ACTIVE -> EnumSet.of(ON_LEAVE, PROBATION, SUSPENDED, WITHDRAWN, GRADUATED);
            case ON_LEAVE -> EnumSet.of(ACTIVE, WITHDRAWN);
            case PROBATION -> EnumSet.of(ACTIVE, SUSPENDED, WITHDRAWN);
            case SUSPENDED -> EnumSet.of(ACTIVE, WITHDRAWN);
            case WITHDRAWN -> EnumSet.of(ACTIVE);
            case GRADUATED -> EnumSet.noneOf(StudentStatus.class);
        };
    }

    public boolean canTransitionTo(StudentStatus next) {
        return allowedNext().contains(next);
    }

    /** ENR-01: statuses that may hold seats in classes. */
    public boolean canEnroll() {
        return this == ACTIVE || this == PROBATION;
    }

    /** STS-04: statuses that release all current seats. */
    public boolean releasesSeats() {
        return this == SUSPENDED || this == WITHDRAWN || this == ON_LEAVE;
    }
}
