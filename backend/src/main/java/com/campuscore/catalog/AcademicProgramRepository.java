package com.campuscore.catalog;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AcademicProgramRepository extends JpaRepository<AcademicProgram, Long> {
    List<AcademicProgram> findAllByOrderByCode();
}
