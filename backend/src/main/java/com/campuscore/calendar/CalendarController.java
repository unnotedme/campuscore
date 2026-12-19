package com.campuscore.calendar;

import com.campuscore.calendar.CalendarService.CalendarItem;
import com.campuscore.calendar.CalendarService.NewEvent;
import jakarta.validation.Valid;
import java.time.Instant;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/calendar")
public class CalendarController {
    private final CalendarService calendar;

    public CalendarController(CalendarService calendar) {
        this.calendar = calendar;
    }

    @GetMapping
    public List<CalendarItem> items(@RequestParam Instant from, @RequestParam Instant to) {
        return calendar.items(from, to);
    }

    @PostMapping("/events")
    @ResponseStatus(HttpStatus.CREATED)
    public CalendarItem create(@Valid @RequestBody NewEvent event) {
        return calendar.create(event);
    }

    @DeleteMapping("/events/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable long id) {
        calendar.delete(id);
    }
}
