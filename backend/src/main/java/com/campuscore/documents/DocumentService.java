package com.campuscore.documents;

import com.campuscore.common.NotFoundException;
import com.campuscore.grades.GradeDtos.CourseLine;
import com.campuscore.grades.GradeDtos.TermRecord;
import com.campuscore.grades.GradeDtos.Transcript;
import com.campuscore.grades.GradeService;
import com.campuscore.student.StudentAccess;
import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.openpdf.text.*;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPTable;
import org.openpdf.text.pdf.PdfWriter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * DOC-01: official transcript and enrollment verification letter as PDF.
 * DOC-02: each issued document gets a code that anyone (an employer, another university) can check online.
 */
@Service
public class DocumentService {
    public record Verification(String code, String kind, Instant issuedAt, String studentName, String summary) {}
    public record Pdf(String fileName, byte[] data) {}

    private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";   // no 0/O, 1/I
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMMM yyyy");
    private static final Color INK = new Color(0x1f, 0x29, 0x37), MUTED = new Color(0x4b, 0x55, 0x63), RULE = new Color(0xd1, 0xd5, 0xdb);

    private final JdbcClient jdbc;
    private final GradeService grades;
    private final StudentAccess access;
    private final Clock clock;
    private final String appUrl;
    private final String institution;
    private final SecureRandom random = new SecureRandom();

    public DocumentService(JdbcClient jdbc, GradeService grades, StudentAccess access, Clock clock,
                           @Value("${campuscore.app-url:http://localhost:5173}") String appUrl,
                           @Value("${campuscore.institution:CampusCore University}") String institution) {
        this.jdbc = jdbc;
        this.grades = grades;
        this.access = access;
        this.clock = clock;
        this.appUrl = appUrl;
        this.institution = institution;
    }

    @Transactional
    public Pdf transcript(long studentId) {
        access.requireView(studentId);
        Transcript t = grades.transcript(studentId);
        String summary = "Official transcript for " + t.studentName() + " (" + t.studentNumber() + "), "
                + (t.program() == null ? "no program" : t.program()) + ". " + t.unitsEarned() + " units earned, cumulative GPA "
                + (t.cumulativeGpa() == null ? "n/a" : t.cumulativeGpa()) + ". Status: " + t.status() + ".";
        String code = issue(studentId, "TRANSCRIPT", summary);

        return render("transcript-" + t.studentNumber() + ".pdf", doc -> {
            header(doc, "Official Academic Transcript");
            facts(doc, List.of(new String[]{"Student", t.studentName()}, new String[]{"Student number", t.studentNumber()},
                    new String[]{"Program", t.program() == null ? "—" : t.program()}, new String[]{"Status", t.status()},
                    new String[]{"Issued", LocalDate.now(clock).format(DAY)}));
            for (TermRecord term : t.terms()) {
                doc.add(heading(term.termName() + " (" + term.termCode() + ")"));
                PdfPTable table = table(new float[]{1.4f, 4f, 0.9f, 0.9f, 0.9f}, "Course", "Title", "Units", "Grade", "Points");
                for (CourseLine c : term.courses()) {
                    cell(table, c.courseCode(), false); cell(table, c.courseTitle(), false);
                    cell(table, String.valueOf(c.units()), true);
                    cell(table, c.grade() != null ? c.grade() : c.status().name().charAt(0) + c.status().name().substring(1).toLowerCase(), true);
                    cell(table, c.points() == null ? "—" : c.points().toPlainString(), true);
                }
                doc.add(table);
                doc.add(small("Term: " + term.unitsEarned() + " of " + term.unitsAttempted() + " units earned · term GPA "
                        + (term.termGpa() == null ? "—" : term.termGpa())));
            }
            doc.add(heading("Summary"));
            facts(doc, List.of(new String[]{"Units attempted", String.valueOf(t.unitsAttempted())},
                    new String[]{"Units earned", String.valueOf(t.unitsEarned())},
                    new String[]{"Cumulative GPA", t.cumulativeGpa() == null ? "—" : t.cumulativeGpa().toPlainString()}));
            footer(doc, code);
        });
    }

    @Transactional
    public Pdf enrollmentLetter(long studentId) {
        access.requireView(studentId);
        record Info(String fullName, String studentNumber, String program, String degreeLevel, String status) {}
        Info s = jdbc.sql("""
                SELECT u.full_name, st.student_number, p.name AS program, p.degree_level, st.status
                FROM student st JOIN app_user u ON u.id = st.user_id LEFT JOIN academic_program p ON p.id = st.program_id
                WHERE st.id = ?""").param(studentId).query(Info.class).optional().orElseThrow(() -> new NotFoundException("Student", studentId));
        record TermLoad(String name, LocalDate startDate, LocalDate endDate, int units) {}
        List<TermLoad> loads = jdbc.sql("""
                SELECT t.name, t.start_date, t.end_date, sum(c.units) AS units FROM enrollment e
                JOIN class_section cs ON cs.id = e.section_id JOIN course c ON c.id = cs.course_id JOIN term t ON t.id = cs.term_id
                WHERE e.student_id = ? AND e.status = 'ENROLLED' GROUP BY t.id ORDER BY t.start_date""")
                .param(studentId).query(TermLoad.class).list();
        int fullTime = "GRADUATE".equals(s.degreeLevel()) ? 9 : 12;
        String loadText = loads.isEmpty() ? "is not currently enrolled in any classes"
                : "is enrolled in " + loads.get(0).name() + " (" + loads.get(0).startDate().format(DAY) + " – "
                + loads.get(0).endDate().format(DAY) + ") for " + loads.get(0).units() + " units, which is "
                + (loads.get(0).units() >= fullTime ? "full-time" : "part-time") + " enrollment";
        String summary = "Enrollment verification for " + s.fullName() + " (" + s.studentNumber() + "): " + loadText + ". Status: " + s.status() + ".";
        String code = issue(studentId, "ENROLLMENT", summary);

        return render("enrollment-" + s.studentNumber() + ".pdf", doc -> {
            header(doc, "Enrollment Verification");
            doc.add(body(LocalDate.now(clock).format(DAY)));
            doc.add(body("To whom it may concern,"));
            doc.add(body("This letter certifies that " + s.fullName() + " (student number " + s.studentNumber() + "), admitted to "
                    + (s.program() == null ? "no program" : "the " + s.program() + " program") + ", " + loadText
                    + ". The student's current status is " + s.status().toLowerCase() + "."));
            doc.add(body("Full-time enrollment at " + institution + " is " + fullTime + " or more units per term for "
                    + ("GRADUATE".equals(s.degreeLevel()) ? "graduate" : "undergraduate") + " students."));
            doc.add(body("Office of the Registrar"));
            footer(doc, code);
        });
    }

    /** DOC-02: public check of a document code. Shows only what the document itself says. */
    public Verification verify(String code) {
        return jdbc.sql("""
                SELECT d.code, d.kind, d.issued_at, u.full_name AS student_name, d.summary FROM document_verification d
                JOIN student s ON s.id = d.student_id JOIN app_user u ON u.id = s.user_id WHERE d.code = ?""")
                .param(code.trim().toUpperCase()).query(Verification.class).optional()
                .orElseThrow(() -> new NotFoundException("Document", code));
    }

    private String issue(long studentId, String kind, String summary) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 9; i++) {
            if (i == 4) { sb.append('-'); continue; }
            sb.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        }
        jdbc.sql("INSERT INTO document_verification (code, student_id, kind, summary) VALUES (?, ?, ?, ?)")
                .params(sb.toString(), studentId, kind, summary).update();
        return sb.toString();
    }

    // ------------------------------------------------------------------ PDF helpers

    private interface Body { void write(Document doc) throws DocumentException; }

    private Pdf render(String fileName, Body body) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A4, 54, 54, 54, 54);
        PdfWriter.getInstance(doc, out);
        doc.addTitle(fileName.replace(".pdf", ""));
        doc.addAuthor(institution);
        doc.setDocumentLanguage("en");
        doc.open();
        try {
            body.write(doc);
        } catch (DocumentException e) {
            throw new IllegalStateException("Could not build PDF", e);
        }
        doc.close();
        return new Pdf(fileName, out.toByteArray());
    }

    private void header(Document doc, String title) throws DocumentException {
        Paragraph inst = new Paragraph(institution, FontFactory.getFont(FontFactory.HELVETICA_BOLD, 18, INK));
        doc.add(inst);
        Paragraph t = new Paragraph(title, FontFactory.getFont(FontFactory.HELVETICA, 13, MUTED));
        t.setSpacingAfter(14);
        doc.add(t);
    }

    private void facts(Document doc, List<String[]> rows) throws DocumentException {
        PdfPTable table = new PdfPTable(new float[]{1.3f, 4f});
        table.setWidthPercentage(100);
        table.setSpacingAfter(8);
        for (String[] r : rows) {
            PdfPCell k = new PdfPCell(new Phrase(r[0], FontFactory.getFont(FontFactory.HELVETICA, 10, MUTED)));
            PdfPCell v = new PdfPCell(new Phrase(r[1], FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10, INK)));
            k.setBorder(Rectangle.NO_BORDER); v.setBorder(Rectangle.NO_BORDER);
            k.setPaddingBottom(4); v.setPaddingBottom(4);
            table.addCell(k); table.addCell(v);
        }
        doc.add(table);
    }

    private Paragraph heading(String text) {
        Paragraph p = new Paragraph(text, FontFactory.getFont(FontFactory.HELVETICA_BOLD, 12, INK));
        p.setSpacingBefore(12);
        p.setSpacingAfter(6);
        return p;
    }

    private Paragraph body(String text) {
        Paragraph p = new Paragraph(text, FontFactory.getFont(FontFactory.HELVETICA, 11, INK));
        p.setSpacingAfter(10);
        p.setLeading(16);
        return p;
    }

    private Paragraph small(String text) {
        Paragraph p = new Paragraph(text, FontFactory.getFont(FontFactory.HELVETICA, 9, MUTED));
        p.setSpacingBefore(4);
        return p;
    }

    private PdfPTable table(float[] widths, String... headers) {
        PdfPTable table = new PdfPTable(widths);
        table.setWidthPercentage(100);
        table.setHeaderRows(1);
        for (String h : headers) {
            PdfPCell c = new PdfPCell(new Phrase(h, FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9, INK)));
            c.setBorder(Rectangle.BOTTOM);
            c.setBorderColor(RULE);
            c.setPaddingBottom(5);
            table.addCell(c);
        }
        return table;
    }

    private void cell(PdfPTable table, String text, boolean right) {
        PdfPCell c = new PdfPCell(new Phrase(text, FontFactory.getFont(FontFactory.HELVETICA, 9, INK)));
        c.setBorder(Rectangle.NO_BORDER);
        c.setPaddingTop(3); c.setPaddingBottom(3);
        if (right) c.setHorizontalAlignment(Element.ALIGN_RIGHT);
        table.addCell(c);
    }

    private void footer(Document doc, String code) throws DocumentException {
        Paragraph p = new Paragraph("Verification code " + code + " — check this document at " + appUrl + "/verify/" + code,
                FontFactory.getFont(FontFactory.HELVETICA, 9, MUTED));
        p.setSpacingBefore(24);
        doc.add(p);
    }
}
