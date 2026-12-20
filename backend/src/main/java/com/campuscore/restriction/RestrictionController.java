package com.campuscore.restriction;

import com.campuscore.restriction.RestrictionService.*;
import com.campuscore.student.StudentAccess;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class RestrictionController {
    public record Decision(boolean approve, String note) {}

    private final RestrictionService service;
    private final StudentAccess access;

    public RestrictionController(RestrictionService service, StudentAccess access) {
        this.service = service;
        this.access = access;
    }

    @GetMapping("/holds/me") public List<Hold> myHolds() { return service.holds(access.me(), false); }
    @GetMapping("/holds") public List<Hold> active() { return service.activeHolds(); }
    @GetMapping("/students/{id}/holds") public List<Hold> holds(@PathVariable long id, @RequestParam(defaultValue = "true") boolean all) {
        return service.holds(id, all);
    }
    @PostMapping("/students/{id}/holds") public Hold place(@PathVariable long id, @RequestBody NewHold r) { return service.place(id, r); }
    @PostMapping("/holds/{id}/release") public Hold release(@PathVariable long id) { return service.release(id); }

    @GetMapping("/overrides/me") public List<OverrideRequest> myOverrides() { return service.myOverrides(); }
    @PostMapping("/overrides") public OverrideRequest request(@RequestBody NewOverride r) { return service.request(r); }
    @GetMapping("/overrides") public List<OverrideRequest> toDecide(@RequestParam(defaultValue = "false") boolean pending) {
        return service.overridesToDecide(pending);
    }
    @PostMapping("/overrides/{id}/decision") public OverrideRequest decide(@PathVariable long id, @RequestBody Decision d) {
        return service.decide(id, d.approve(), d.note());
    }
    @PostMapping("/overrides/{id}/cancel") public OverrideRequest cancel(@PathVariable long id) { return service.cancel(id); }

    @GetMapping("/appointments/me") public List<MyAppointment> myAppointments() { return service.myAppointments(); }

    @GetMapping("/admin/appointments") @PreAuthorize("hasRole('ADMIN')")
    public List<Appointment> appointments(@RequestParam(required = false) Long termId) { return service.appointments(termId); }

    @PostMapping("/admin/appointments") @PreAuthorize("hasRole('ADMIN')")
    public Appointment save(@RequestBody NewAppointment r) { return service.saveAppointment(r); }

    @DeleteMapping("/admin/appointments/{id}") @PreAuthorize("hasRole('ADMIN')")
    public void delete(@PathVariable long id) { service.deleteAppointment(id); }
}
