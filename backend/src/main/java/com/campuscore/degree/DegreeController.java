package com.campuscore.degree;

import com.campuscore.student.StudentAccess;
import java.util.List;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/degree")
public class DegreeController {
    public record AddItem(long termId, long courseId) {}
    public record MoveItem(long termId) {}
    public record Review(boolean approve, String comment) {}

    private final DegreeService service;
    private final StudentAccess access;

    public DegreeController(DegreeService service, StudentAccess access) {
        this.service = service;
        this.access = access;
    }

    @GetMapping("/me/audit") public DegreeAudit.Result myAudit() { return service.audit(access.me()); }
    @GetMapping("/me/plan") public DegreeService.Plan myPlan() { return service.plan(access.me()); }
    @PostMapping("/me/plan/submit") public DegreeService.Plan submit() { return service.submit(access.me()); }
    @GetMapping("/plan-terms") public List<DegreeService.PlanTermOption> terms() { return service.planTerms(); }

    @GetMapping("/students/{id}/audit") public DegreeAudit.Result audit(@PathVariable long id) { return service.audit(id); }
    @GetMapping("/students/{id}/plan") public DegreeService.Plan plan(@PathVariable long id) { return service.plan(id); }

    @PostMapping("/students/{id}/plan/items")
    public DegreeService.Plan add(@PathVariable long id, @RequestBody AddItem r) { return service.addItem(id, r.termId(), r.courseId()); }

    @PatchMapping("/students/{id}/plan/items/{itemId}")
    public DegreeService.Plan move(@PathVariable long id, @PathVariable long itemId, @RequestBody MoveItem r) {
        return service.moveItem(id, itemId, r.termId());
    }

    @DeleteMapping("/students/{id}/plan/items/{itemId}")
    public DegreeService.Plan remove(@PathVariable long id, @PathVariable long itemId) { return service.removeItem(id, itemId); }

    @PostMapping("/students/{id}/plan/review")
    public DegreeService.Plan review(@PathVariable long id, @RequestBody Review r) { return service.review(id, r.approve(), r.comment()); }
}
