package com.campuscore.coursework;

import com.campuscore.coursework.CourseworkDtos.MaterialDto;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AssignmentRepository extends JpaRepository<Assignment, Long> {
    List<Assignment> findBySectionIdOrderByDueAtAsc(Long sectionId);

    @Query("select a from Assignment a where a.section.id in :sectionIds and a.dueAt between :from and :to order by a.dueAt")
    List<Assignment> findDueBetween(@Param("sectionIds") Collection<Long> sectionIds,
                                    @Param("from") Instant from, @Param("to") Instant to);

    @Query("select a from Assignment a where a.dueAt between :from and :to")
    List<Assignment> findAllDueBetween(@Param("from") Instant from, @Param("to") Instant to);
}
