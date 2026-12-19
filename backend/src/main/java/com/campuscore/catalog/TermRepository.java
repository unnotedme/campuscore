package com.campuscore.catalog;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TermRepository extends JpaRepository<Term, Long> {
    List<Term> findAllByOrderByStartDateDesc();

    /** The term in session on the given day, if any. */
    Optional<Term> findFirstByStartDateLessThanEqualAndEndDateGreaterThanEqual(LocalDate a, LocalDate b);
}
