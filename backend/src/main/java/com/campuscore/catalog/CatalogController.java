package com.campuscore.catalog;

import com.campuscore.catalog.CatalogDtos.*;
import com.campuscore.common.CurrentUser;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
public class CatalogController {
    private final CatalogService catalog;
    private final CurrentUser currentUser;

    public CatalogController(CatalogService catalog, CurrentUser currentUser) {
        this.catalog = catalog;
        this.currentUser = currentUser;
    }

    // ---- public catalogue (read-only)
    @GetMapping("/api/catalog/programs")
    public List<ProgramDto> programs() { return catalog.programs(); }

    @GetMapping("/api/catalog/courses")
    public List<CourseDto> courses(@RequestParam(required = false) String q) { return catalog.courses(q); }

    @GetMapping("/api/catalog/courses/{id}")
    public CourseDto course(@PathVariable long id) { return catalog.course(id); }

    @GetMapping("/api/catalog/terms")
    public List<TermDto> terms() { return catalog.terms(); }

    @GetMapping("/api/catalog/terms/{termId}/sections")
    public List<SectionDto> sections(@PathVariable long termId, @RequestParam(required = false) String q) {
        return catalog.sections(termId, q);
    }

    @GetMapping("/api/catalog/sections/{id}")
    public SectionDto section(@PathVariable long id) { return catalog.section(id); }

    // ---- professors
    @GetMapping("/api/teaching/sections")
    @PreAuthorize("hasRole('PROFESSOR')")
    public List<SectionDto> teaching() { return catalog.teaching(currentUser.id()); }

    // ---- administration
    @PostMapping("/api/admin/programs")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    public ProgramDto createProgram(@Valid @RequestBody ProgramRequest r) { return catalog.saveProgram(null, r); }

    @PutMapping("/api/admin/programs/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ProgramDto updateProgram(@PathVariable long id, @Valid @RequestBody ProgramRequest r) { return catalog.saveProgram(id, r); }

    @PostMapping("/api/admin/courses")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    public CourseDto createCourse(@Valid @RequestBody CourseRequest r) { return catalog.saveCourse(null, r); }

    @PutMapping("/api/admin/courses/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public CourseDto updateCourse(@PathVariable long id, @Valid @RequestBody CourseRequest r) { return catalog.saveCourse(id, r); }

    @PostMapping("/api/admin/terms")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    public TermDto createTerm(@Valid @RequestBody TermRequest r) { return catalog.saveTerm(null, r); }

    @PutMapping("/api/admin/terms/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public TermDto updateTerm(@PathVariable long id, @Valid @RequestBody TermRequest r) { return catalog.saveTerm(id, r); }

    @PostMapping("/api/admin/sections")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    public SectionDto createSection(@Valid @RequestBody SectionRequest r) { return catalog.saveSection(null, r); }

    @PutMapping("/api/admin/sections/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public SectionDto updateSection(@PathVariable long id, @Valid @RequestBody SectionRequest r) { return catalog.saveSection(id, r); }
}
