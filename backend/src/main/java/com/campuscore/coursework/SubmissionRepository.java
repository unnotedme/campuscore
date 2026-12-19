package com.campuscore.coursework;

import com.campuscore.coursework.CourseworkDtos.MaterialDto;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SubmissionRepository extends JpaRepository<Submission, Long> {
    Optional<Submission> findByAssignmentIdAndStudentId(Long assignmentId, Long studentId);
    List<Submission> findByAssignmentIdOrderBySubmittedAtAsc(Long assignmentId);
    long countByAssignmentIdAndGradedAtIsNull(Long assignmentId);
    long countByAssignmentId(Long assignmentId);

    @Query("select s from Submission s where s.student.id = :studentId and s.assignment.id in :assignmentIds")
    List<Submission> findForStudent(@Param("studentId") Long studentId,
                                    @Param("assignmentIds") Collection<Long> assignmentIds);
}
