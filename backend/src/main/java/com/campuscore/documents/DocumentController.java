package com.campuscore.documents;

import com.campuscore.student.StudentAccess;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class DocumentController {
    private final DocumentService documents;
    private final StudentAccess access;

    public DocumentController(DocumentService documents, StudentAccess access) {
        this.documents = documents;
        this.access = access;
    }

    @GetMapping("/documents/me/transcript.pdf") public ResponseEntity<byte[]> myTranscript() { return pdf(documents.transcript(access.me())); }
    @GetMapping("/documents/me/enrollment-letter.pdf") public ResponseEntity<byte[]> myLetter() { return pdf(documents.enrollmentLetter(access.me())); }
    @GetMapping("/students/{id}/transcript.pdf") public ResponseEntity<byte[]> transcript(@PathVariable long id) { return pdf(documents.transcript(id)); }
    @GetMapping("/students/{id}/enrollment-letter.pdf") public ResponseEntity<byte[]> letter(@PathVariable long id) { return pdf(documents.enrollmentLetter(id)); }

    /** Public: anyone holding a code can check it. */
    @GetMapping("/verify/{code}") public DocumentService.Verification verify(@PathVariable String code) { return documents.verify(code); }

    private static ResponseEntity<byte[]> pdf(DocumentService.Pdf pdf) {
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(pdf.fileName()).build().toString())
                .body(pdf.data());
    }
}
