package com.campuscore.catalog;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ClassSectionRepository extends JpaRepository<ClassSection, Long> {
    List<ClassSection> findByTermIdOrderByCourseCodeAscSectionCodeAsc(Long termId);
    List<ClassSection> findByInstructorIdOrderByTermStartDateDescCourseCodeAsc(Long instructorId);

    /**
     * SELECT … FOR UPDATE on the section row: serialises concurrent seat decisions for the
     * same section so two students can never both take the last seat.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from ClassSection s where s.id = :id")
    Optional<ClassSection> lockById(@Param("id") Long id);
}
