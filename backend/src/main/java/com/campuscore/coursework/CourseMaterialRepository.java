package com.campuscore.coursework;

import com.campuscore.coursework.CourseworkDtos.MaterialDto;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CourseMaterialRepository extends JpaRepository<CourseMaterial, Long> {
    /** Listing without loading file bytes. */
    @Query("""
            select new com.campuscore.coursework.CourseworkDtos$MaterialDto(
                m.id, m.sectionId, m.title, m.description, m.fileName, m.contentType, m.sizeBytes, m.uploadedAt)
            from CourseMaterial m where m.sectionId = :sectionId order by m.uploadedAt desc""")
    List<MaterialDto> listForSection(@Param("sectionId") Long sectionId);
}
