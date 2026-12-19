package com.campuscore.student;

import static com.campuscore.student.StudentStatus.*;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** STS-02 transition matrix. */
class StudentStatusTest {

    @ParameterizedTest(name = "{0} -> {1} allowed={2}")
    @CsvSource({
            "APPLICANT, ACTIVE, true", "APPLICANT, WITHDRAWN, true", "APPLICANT, PROBATION, false",
            "ACTIVE, PROBATION, true", "ACTIVE, GRADUATED, true", "ACTIVE, APPLICANT, false",
            "ON_LEAVE, ACTIVE, true", "ON_LEAVE, PROBATION, false",
            "PROBATION, ACTIVE, true", "PROBATION, SUSPENDED, true", "PROBATION, GRADUATED, false",
            "SUSPENDED, ACTIVE, true", "SUSPENDED, ON_LEAVE, false",
            "WITHDRAWN, ACTIVE, true", "WITHDRAWN, GRADUATED, false",
            "GRADUATED, ACTIVE, false", "GRADUATED, WITHDRAWN, false"})
    void transitions(StudentStatus from, StudentStatus to, boolean allowed) {
        assertThat(from.canTransitionTo(to)).isEqualTo(allowed);
    }

    @Test
    void onlyActiveAndProbationMayEnroll() {
        for (StudentStatus s : values()) {
            assertThat(s.canEnroll()).isEqualTo(s == ACTIVE || s == PROBATION);
        }
    }

    @Test
    void sts04_leavingStatusesReleaseSeats() {
        assertThat(SUSPENDED.releasesSeats()).isTrue();
        assertThat(WITHDRAWN.releasesSeats()).isTrue();
        assertThat(ON_LEAVE.releasesSeats()).isTrue();
        assertThat(PROBATION.releasesSeats()).isFalse();
    }
}
