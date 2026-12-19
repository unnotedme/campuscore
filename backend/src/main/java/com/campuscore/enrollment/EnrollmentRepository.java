package com.campuscore.enrollment;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EnrollmentRepository extends JpaRepository<Enrollment, Long> {

    @Query("""
            select e from Enrollment e
            where e.student.id = :studentId and e.section.term.id = :termId and e.status in :statuses""")
    List<Enrollment> findForStudentInTerm(@Param("studentId") Long studentId, @Param("termId") Long termId,
                                          @Param("statuses") Collection<EnrollmentStatus> statuses);

    /** Academic history: every enrollment that carries a grade. */
    @Query("select e from Enrollment e where e.student.id = :studentId and e.grade is not null")
    List<Enrollment> findGraded(@Param("studentId") Long studentId);

    @Query("""
            select e from Enrollment e
            where e.student.id = :studentId
            order by e.section.term.startDate desc, e.section.course.code""")
    List<Enrollment> findAllForStudent(@Param("studentId") Long studentId);

    long countBySectionIdAndStatus(Long sectionId, EnrollmentStatus status);

    List<Enrollment> findBySectionIdAndStatusOrderByWaitlistPositionAsc(Long sectionId, EnrollmentStatus status);

    @Query("""
            select e from Enrollment e
            where e.section.id = :sectionId and e.status in :statuses
            order by e.student.user.fullName""")
    List<Enrollment> findRoster(@Param("sectionId") Long sectionId,
                                @Param("statuses") Collection<EnrollmentStatus> statuses);

    @Query("select coalesce(max(e.waitlistPosition), 0) from Enrollment e where e.section.id = :sectionId and e.status = com.campuscore.enrollment.EnrollmentStatus.WAITLISTED")
    int maxWaitlistPosition(@Param("sectionId") Long sectionId);

    /** STS-04: seats in terms that have not ended yet. */
    @Query("""
            select e from Enrollment e
            where e.student.id = :studentId and e.status in (com.campuscore.enrollment.EnrollmentStatus.ENROLLED, com.campuscore.enrollment.EnrollmentStatus.WAITLISTED)
              and e.section.term.endDate >= :today""")
    List<Enrollment> findActiveInOpenTerms(@Param("studentId") Long studentId, @Param("today") LocalDate today);

    /** Seat counts for every section of a term: rows of [sectionId, status, count]. */
    @Query("""
            select e.section.id, e.status, count(e) from Enrollment e
            where e.section.term.id = :termId and e.status in (com.campuscore.enrollment.EnrollmentStatus.ENROLLED, com.campuscore.enrollment.EnrollmentStatus.WAITLISTED, com.campuscore.enrollment.EnrollmentStatus.COMPLETED)
            group by e.section.id, e.status""")
    List<Object[]> seatCountsForTerm(@Param("termId") Long termId);

    /** Active (enrolled or waitlisted) seat of a student in a section. */
    @Query("""
            select e from Enrollment e
            where e.student.id = :studentId and e.section.id = :sectionId and e.status in (com.campuscore.enrollment.EnrollmentStatus.ENROLLED, com.campuscore.enrollment.EnrollmentStatus.WAITLISTED)""")
    Optional<Enrollment> findActiveSeat(@Param("studentId") Long studentId, @Param("sectionId") Long sectionId);

    @Query("""
            select count(e) > 0 from Enrollment e
            where e.student.id = :studentId and e.section.instructor.id = :instructorId
              and e.status in (com.campuscore.enrollment.EnrollmentStatus.ENROLLED, com.campuscore.enrollment.EnrollmentStatus.WAITLISTED, com.campuscore.enrollment.EnrollmentStatus.COMPLETED)""")
    boolean isStudentOfInstructor(@Param("studentId") Long studentId, @Param("instructorId") Long instructorId);

    @Query("""
            select e from Enrollment e
            where e.student.id = :studentId and e.status in (com.campuscore.enrollment.EnrollmentStatus.ENROLLED, com.campuscore.enrollment.EnrollmentStatus.WAITLISTED)
            order by e.section.term.startDate, e.section.course.code""")
    List<Enrollment> findAllActiveForStudent(@Param("studentId") Long studentId);
}
