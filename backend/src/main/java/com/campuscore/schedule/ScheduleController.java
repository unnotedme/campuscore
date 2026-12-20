package com.campuscore.schedule;

import com.campuscore.student.StudentAccess;
import java.util.List;
import org.springframework.web.bind.annotation.*;

/** SCH-01: the visual schedule builder. */
@RestController
@RequestMapping("/api/schedule-builder")
public class ScheduleController {
    public record Request(long termId, List<Long> courseIds, Integer limit, boolean avoidWaitlist, boolean keepCurrent) {}

    private final ScheduleService service;
    private final StudentAccess access;

    public ScheduleController(ScheduleService service, StudentAccess access) {
        this.service = service;
        this.access = access;
    }

    @PostMapping
    public ScheduleBuilder.Result build(@RequestBody Request r) {
        return service.build(access.me(), r.termId(), r.courseIds(), r.limit() == null ? 12 : r.limit(), r.avoidWaitlist(), r.keepCurrent());
    }
}
