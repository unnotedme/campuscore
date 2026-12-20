package com.campuscore.enrollment;

/** Published when a student gains or loses an enrolled seat; tuition is re-assessed from it (FIN-03). */
public record SeatChangedEvent(long studentId, long termId) {}
