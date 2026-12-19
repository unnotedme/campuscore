package com.campuscore.grades;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GradeScaleRepository extends JpaRepository<GradeScale, String> {
    List<GradeScale> findAllByOrderBySortOrder();

    default Map<String, GradeScale> asMap() {
        return findAll().stream().collect(Collectors.toMap(GradeScale::getLetter, Function.identity()));
    }
}
