package com.campuscore.calendar;

import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CalendarEventRepository extends JpaRepository<CalendarEvent, Long> {
    List<CalendarEvent> findByOwnerIdAndStartsAtBetweenOrderByStartsAt(Long ownerId, Instant from, Instant to);
}
