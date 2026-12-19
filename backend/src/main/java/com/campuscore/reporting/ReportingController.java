package com.campuscore.reporting;

import com.campuscore.reporting.ReportingService.Report;
import com.campuscore.reporting.ReportingService.ReportInfo;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** Admin-only (see SecurityConfig). */
@RestController
@RequestMapping("/api/reports")
public class ReportingController {
    private final ReportingService reports;

    public ReportingController(ReportingService reports) {
        this.reports = reports;
    }

    @GetMapping
    public List<ReportInfo> catalogue() {
        return reports.catalogue();
    }

    @GetMapping("/{id}")
    public Report run(@PathVariable String id, @RequestParam(required = false) Long termId) {
        return reports.run(id, termId);
    }

    @GetMapping(value = "/{id}/csv")
    public ResponseEntity<byte[]> csv(@PathVariable String id, @RequestParam(required = false) Long termId) {
        Report report = reports.run(id, termId);
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(id + ".csv").build().toString())
                .body(reports.toCsv(report).getBytes(StandardCharsets.UTF_8));
    }
}
