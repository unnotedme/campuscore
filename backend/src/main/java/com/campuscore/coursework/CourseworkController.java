package com.campuscore.coursework;

import com.campuscore.coursework.CourseworkDtos.*;
import com.campuscore.coursework.CourseworkService.FileDownload;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api")
public class CourseworkController {
    private final CourseworkService coursework;

    public CourseworkController(CourseworkService coursework) {
        this.coursework = coursework;
    }

    @GetMapping("/sections/{sectionId}/materials")
    public List<MaterialDto> materials(@PathVariable long sectionId) {
        return coursework.materials(sectionId);
    }

    @PostMapping(path = "/sections/{sectionId}/materials", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public MaterialDto upload(@PathVariable long sectionId, @RequestParam String title,
                              @RequestParam(required = false) String description,
                              @RequestPart(required = false) MultipartFile file) {
        return coursework.upload(sectionId, title, description, file);
    }

    @GetMapping("/materials/{id}/download")
    public ResponseEntity<byte[]> downloadMaterial(@PathVariable long id) {
        return file(coursework.downloadMaterial(id));
    }

    @DeleteMapping("/materials/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteMaterial(@PathVariable long id) {
        coursework.deleteMaterial(id);
    }

    @GetMapping("/sections/{sectionId}/assignments")
    public List<AssignmentDto> assignments(@PathVariable long sectionId) {
        return coursework.assignments(sectionId);
    }

    @PostMapping("/sections/{sectionId}/assignments")
    @ResponseStatus(HttpStatus.CREATED)
    public AssignmentDto create(@PathVariable long sectionId, @Valid @RequestBody AssignmentRequest r) {
        return coursework.createAssignment(sectionId, r);
    }

    @PutMapping("/assignments/{id}")
    public AssignmentDto update(@PathVariable long id, @Valid @RequestBody AssignmentRequest r) {
        return coursework.updateAssignment(id, r);
    }

    @DeleteMapping("/assignments/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable long id) {
        coursework.deleteAssignment(id);
    }

    @PostMapping(path = "/assignments/{id}/submissions", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public SubmissionDto submit(@PathVariable long id, @RequestParam(required = false) String content,
                                @RequestPart(required = false) MultipartFile file) {
        return coursework.submit(id, content, file);
    }

    @GetMapping("/assignments/{id}/submissions")
    public List<SubmissionDto> submissions(@PathVariable long id) {
        return coursework.submissions(id);
    }

    @PostMapping("/submissions/{id}/score")
    public SubmissionDto score(@PathVariable long id, @Valid @RequestBody ScoreRequest r) {
        return coursework.score(id, r);
    }

    @GetMapping("/submissions/{id}/download")
    public ResponseEntity<byte[]> downloadSubmission(@PathVariable long id) {
        return file(coursework.downloadSubmission(id));
    }

    private static ResponseEntity<byte[]> file(FileDownload f) {
        MediaType type = f.contentType() == null ? MediaType.APPLICATION_OCTET_STREAM : MediaType.parseMediaType(f.contentType());
        return ResponseEntity.ok()
                .contentType(type)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(f.fileName() == null ? "download" : f.fileName()).build().toString())
                .body(f.data());
    }
}
