package com.campuscore.student;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

public interface StudentRepository extends JpaRepository<Student, Long>, JpaSpecificationExecutor<Student> {
    List<Student> findByAdvisorId(Long advisorId);
    Optional<Student> findByUserId(Long userId);

    @Query(value = "SELECT nextval('student_number_seq')", nativeQuery = true)
    long nextStudentNumber();
}
