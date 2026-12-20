package com.campuscore.teaching;

import com.campuscore.catalog.ClassSection;
import com.campuscore.common.BusinessRuleException;
import com.campuscore.common.CurrentUser;
import com.campuscore.common.ForbiddenException;
import com.campuscore.common.NotFoundException;
import com.campuscore.coursework.SectionAccess;
import com.campuscore.notification.NotificationService;
import com.campuscore.settings.SettingKey;
import com.campuscore.settings.SettingsService;
import com.campuscore.student.StudentRepository;
import com.campuscore.student.StudentStatusService;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Gradebook (GBK), grade changes (GCR), attendance (ATT), announcements (ANN) and course evaluations (EVL). */
@Service
public class TeachingService {
    // ---- DTOs
    public record CategoryDto(Long id, String name, BigDecimal weight, int assignments) {}
    public record CategoryInput(Long id, String name, BigDecimal weight) {}
    public record GradebookColumn(long assignmentId, String title, Long categoryId, BigDecimal maxPoints, Instant dueAt) {}
    public record GradebookRow(long enrollmentId, long studentId, String studentName, String studentNumber, String finalGrade,
                               Map<Long, BigDecimal> scores, List<Gradebook.CategoryScore> categories, BigDecimal percent,
                               String suggestedGrade, BigDecimal attendanceRate) {}
    public record GradebookView(long sectionId, String section, List<CategoryDto> categories, List<GradebookColumn> columns,
                                List<GradebookRow> rows) {}
    public record MyStanding(long sectionId, String section, List<Gradebook.CategoryScore> categories, BigDecimal percent,
                             String suggestedGrade, BigDecimal attendanceRate) {}

    public record GradeChange(long id, long enrollmentId, String studentName, String section, String oldGrade, String newGrade,
                              String reason, String status, String requestedBy, Instant createdAt, String decidedBy,
                              String decisionNote) {}
    public record NewGradeChange(long enrollmentId, String newGrade, String reason) {}

    public record AttendanceEntry(long studentId, String studentName, String status) {}
    public record AttendanceSheet(long sectionId, LocalDate date, boolean recorded, List<AttendanceEntry> entries) {}
    public record AttendanceSummary(long studentId, String studentName, int sessions, int attended, BigDecimal rate, boolean atRisk) {}

    public record Announcement(long id, long sectionId, String section, String title, String body, String author, Instant createdAt) {}
    public record NewAnnouncement(String title, String body) {}

    public record PendingEvaluation(long sectionId, String section, String courseTitle, String instructor, LocalDate closesOn) {}
    public record EvaluationInput(int ratingCourse, int ratingInstructor, int ratingWorkload, String comment) {}
    public record EvaluationResults(long sectionId, String section, long responses, long enrolled, boolean visible,
                                    BigDecimal avgCourse, BigDecimal avgInstructor, BigDecimal avgWorkload,
                                    List<String> comments, String note) {}

    static final int EVALUATION_OPENS_DAYS_BEFORE_END = 21;
    static final int EVALUATION_CLOSES_DAYS_AFTER_END = 60;
    /** EVL-03: results are shown only with at least this many responses, to protect anonymity. */
    static final int EVALUATION_MIN_RESPONSES = 3;

    private final JdbcClient jdbc;
    private final SectionAccess access;
    private final CurrentUser currentUser;
    private final NotificationService notifications;
    private final SettingsService settings;
    private final StudentRepository students;
    private final StudentStatusService statusService;
    private final Clock clock;

    public TeachingService(JdbcClient jdbc, SectionAccess access, CurrentUser currentUser, NotificationService notifications,
                           SettingsService settings, StudentRepository students, StudentStatusService statusService, Clock clock) {
        this.jdbc = jdbc;
        this.access = access;
        this.currentUser = currentUser;
        this.notifications = notifications;
        this.settings = settings;
        this.students = students;
        this.statusService = statusService;
        this.clock = clock;
    }

    // ================================================================== gradebook

    public List<CategoryDto> categories(long sectionId) {
        access.requireMember(sectionId);
        return jdbc.sql("""
                SELECT g.id, g.name, g.weight, (SELECT count(*) FROM assignment a WHERE a.category_id = g.id) AS assignments
                FROM grade_category g WHERE g.section_id = ? ORDER BY g.name""").param(sectionId).query(CategoryDto.class).list();
    }

    /** GBK-01: weights are positive and add up to at most 100. Categories left out are deleted. */
    @Transactional
    public List<CategoryDto> saveCategories(long sectionId, List<CategoryInput> input) {
        access.requireStaff(sectionId);
        BigDecimal sum = BigDecimal.ZERO;
        Set<String> names = new HashSet<>();
        for (CategoryInput c : input) {
            if (c.name() == null || c.name().isBlank()) throw new BusinessRuleException("GBK-01", "Every category needs a name");
            if (!names.add(c.name().trim().toLowerCase())) throw new BusinessRuleException("GBK-01", "Category names must be unique");
            if (c.weight() == null || c.weight().signum() <= 0) throw new BusinessRuleException("GBK-01", c.name() + ": weight must be above 0");
            sum = sum.add(c.weight());
        }
        if (sum.compareTo(BigDecimal.valueOf(100)) > 0) {
            throw new BusinessRuleException("GBK-01", "Weights add up to " + sum.stripTrailingZeros().toPlainString() + "%, more than 100%");
        }
        List<Long> keep = input.stream().map(CategoryInput::id).filter(Objects::nonNull).toList();
        jdbc.sql("DELETE FROM grade_category WHERE section_id = :s AND (cardinality(CAST(:keep AS BIGINT[])) = 0 OR id <> ALL (CAST(:keep AS BIGINT[])))")
                .param("s", sectionId).param("keep", keep.toArray(new Long[0])).update();
        for (CategoryInput c : input) {
            if (c.id() == null) {
                jdbc.sql("INSERT INTO grade_category (section_id, name, weight) VALUES (?, ?, ?)").params(sectionId, c.name().trim(), c.weight()).update();
            } else {
                jdbc.sql("UPDATE grade_category SET name = ?, weight = ? WHERE id = ? AND section_id = ?")
                        .params(c.name().trim(), c.weight(), c.id(), sectionId).update();
            }
        }
        return categories(sectionId);
    }

    @Transactional
    public void setAssignmentCategory(long assignmentId, Long categoryId) {
        long sectionId = jdbc.sql("SELECT section_id FROM assignment WHERE id = ?").param(assignmentId).query(Long.class)
                .optional().orElseThrow(() -> new NotFoundException("Assignment", assignmentId));
        access.requireStaff(sectionId);
        if (categoryId != null && !jdbc.sql("SELECT EXISTS (SELECT 1 FROM grade_category WHERE id = ? AND section_id = ?)")
                .params(categoryId, sectionId).query(Boolean.class).single()) {
            throw new BusinessRuleException("GBK-01", "That category belongs to another class");
        }
        jdbc.sql("UPDATE assignment SET category_id = ? WHERE id = ?").params(categoryId, assignmentId).update();
    }

    @Transactional(readOnly = true)
    public GradebookView gradebook(long sectionId) {
        ClassSection s = access.requireStaff(sectionId);
        List<Gradebook.Category> cats = categoryModels(sectionId);
        List<GradebookColumn> columns = jdbc.sql("""
                SELECT id AS assignment_id, title, category_id, max_points, due_at FROM assignment WHERE section_id = ? ORDER BY due_at""")
                .param(sectionId).query(GradebookColumn.class).list();
        record Seat(long enrollmentId, long studentId, String studentName, String studentNumber, String grade) {}
        List<Seat> seats = jdbc.sql("""
                SELECT e.id AS enrollment_id, st.id AS student_id, u.full_name AS student_name, st.student_number, e.grade
                FROM enrollment e JOIN student st ON st.id = e.student_id JOIN app_user u ON u.id = st.user_id
                WHERE e.section_id = ? AND e.status IN ('ENROLLED', 'COMPLETED') ORDER BY u.full_name""")
                .param(sectionId).query(Seat.class).list();
        Map<Long, BigDecimal> attendance = attendanceRates(sectionId);
        Instant now = clock.instant();
        Map<String, BigDecimal> scores = scores(sectionId);
        List<GradebookRow> rows = new ArrayList<>();
        for (Seat seat : seats) {
            Map<Long, BigDecimal> mine = new LinkedHashMap<>();
            List<Gradebook.Item> items = new ArrayList<>();
            for (GradebookColumn c : columns) {
                BigDecimal score = scores.get(seat.studentId() + ":" + c.assignmentId());
                if (score != null) mine.put(c.assignmentId(), score);
                items.add(new Gradebook.Item(c.assignmentId(), c.categoryId(), c.maxPoints(), score,
                        score != null || c.dueAt().isBefore(now)));
            }
            Gradebook.Result r = Gradebook.compute(cats, items);
            rows.add(new GradebookRow(seat.enrollmentId(), seat.studentId(), seat.studentName(), seat.studentNumber(), seat.grade(),
                    mine, r.categories(), r.percent(), r.suggestedGrade(), attendance.get(seat.studentId())));
        }
        return new GradebookView(sectionId, s.label(), categories(sectionId), columns, rows);
    }

    /** GBK-04: a student sees their own running grade. */
    @Transactional(readOnly = true)
    public MyStanding myStanding(long sectionId) {
        ClassSection s = access.requireMember(sectionId);
        long studentId = access.currentStudent().orElseThrow(() -> new ForbiddenException("Students only")).getId();
        Instant now = clock.instant();
        Map<String, BigDecimal> scores = scores(sectionId);
        List<Gradebook.Item> items = jdbc.sql("SELECT id, category_id, max_points, due_at FROM assignment WHERE section_id = ?")
                .param(sectionId).query((rs, i) -> {
                    long id = rs.getLong(1);
                    BigDecimal score = scores.get(studentId + ":" + id);
                    return new Gradebook.Item(id, (Long) rs.getObject(2), rs.getBigDecimal(3), score,
                            score != null || rs.getTimestamp(4).toInstant().isBefore(now));
                }).list();
        Gradebook.Result r = Gradebook.compute(categoryModels(sectionId), items);
        return new MyStanding(sectionId, s.label(), r.categories(), r.percent(), r.suggestedGrade(),
                attendanceRates(sectionId).get(studentId));
    }

    private List<Gradebook.Category> categoryModels(long sectionId) {
        return jdbc.sql("SELECT id, name, weight FROM grade_category WHERE section_id = ? ORDER BY name").param(sectionId)
                .query(Gradebook.Category.class).list();
    }

    private Map<String, BigDecimal> scores(long sectionId) {
        Map<String, BigDecimal> out = new HashMap<>();
        jdbc.sql("""
                SELECT s.student_id, s.assignment_id, s.score FROM submission s JOIN assignment a ON a.id = s.assignment_id
                WHERE a.section_id = ? AND s.score IS NOT NULL""").param(sectionId)
                .query((rs, i) -> out.put(rs.getLong(1) + ":" + rs.getLong(2), rs.getBigDecimal(3))).list();
        return out;
    }

    // ================================================================== grade changes

    private static final String GC_SELECT = """
            SELECT r.id, r.enrollment_id, su.full_name AS student_name, c.code || '-' || cs.section_code || ' ' || t.code AS section,
                   r.old_grade, r.new_grade, r.reason, r.status, ru.full_name AS requested_by, r.created_at,
                   du.full_name AS decided_by, r.decision_note
            FROM grade_change_request r JOIN enrollment e ON e.id = r.enrollment_id
            JOIN student st ON st.id = e.student_id JOIN app_user su ON su.id = st.user_id
            JOIN class_section cs ON cs.id = e.section_id JOIN course c ON c.id = cs.course_id JOIN term t ON t.id = cs.term_id
            JOIN app_user ru ON ru.id = r.requested_by LEFT JOIN app_user du ON du.id = r.decided_by
            """;

    public List<GradeChange> gradeChanges() {
        if (currentUser.isAdmin()) return jdbc.sql(GC_SELECT + " ORDER BY r.status = 'PENDING' DESC, r.created_at DESC").query(GradeChange.class).list();
        if (!currentUser.isProfessor()) throw new ForbiddenException("Instructors and the registrar only");
        return jdbc.sql(GC_SELECT + " WHERE r.requested_by = ? ORDER BY r.created_at DESC").param(currentUser.id()).query(GradeChange.class).list();
    }

    /** GCR-01: after a term ends, an instructor changes a posted grade only through a request to the registrar. */
    @Transactional
    public GradeChange requestGradeChange(NewGradeChange r) {
        record Row(long sectionId, String status, String grade) {}
        Row e = jdbc.sql("SELECT section_id, status, grade FROM enrollment WHERE id = ?").param(r.enrollmentId())
                .query(Row.class).optional().orElseThrow(() -> new NotFoundException("Enrollment", r.enrollmentId()));
        access.requireStaff(e.sectionId());
        if (!"COMPLETED".equals(e.status())) throw new BusinessRuleException("GCR-01", "Only a posted final grade can be changed");
        String letter = r.newGrade() == null ? "" : r.newGrade().trim().toUpperCase();
        if (!jdbc.sql("SELECT EXISTS (SELECT 1 FROM grade_scale WHERE letter = ? AND letter <> 'W')").param(letter).query(Boolean.class).single()) {
            throw new BusinessRuleException("GRD-01", "'" + r.newGrade() + "' is not a gradable value");
        }
        if (letter.equals(e.grade())) throw new BusinessRuleException("GCR-01", "The new grade is the same as the current one");
        if (r.reason() == null || r.reason().trim().length() < 10) throw new BusinessRuleException("GCR-01", "Explain the change in at least 10 characters");
        boolean pending = jdbc.sql("SELECT EXISTS (SELECT 1 FROM grade_change_request WHERE enrollment_id = ? AND status = 'PENDING')")
                .param(r.enrollmentId()).query(Boolean.class).single();
        if (pending) throw new BusinessRuleException("GCR-02", "There is already a pending change for this grade");
        long id = jdbc.sql("""
                INSERT INTO grade_change_request (enrollment_id, requested_by, old_grade, new_grade, reason)
                VALUES (?, ?, ?, ?, ?) RETURNING id""")
                .params(r.enrollmentId(), currentUser.id(), e.grade(), letter, r.reason().trim()).query(Long.class).single();
        jdbc.sql("SELECT id FROM app_user WHERE role = 'ADMIN'").query(Long.class).list().forEach(admin ->
                notifications.notify(admin, "GRADE_CHANGE", "Grade change request", "A grade change is waiting for approval.", "/admin/grade-changes"));
        return gradeChange(id);
    }

    /** GCR-03: the registrar approves (the grade, GPA and standing update) or denies. */
    @Transactional
    public GradeChange decideGradeChange(long id, boolean approve, String note) {
        if (!currentUser.isAdmin()) throw new ForbiddenException("Only the registrar decides grade changes");
        GradeChange gc = gradeChange(id);
        if (!"PENDING".equals(gc.status())) throw new BusinessRuleException("GCR-03", "This request was already decided");
        jdbc.sql("UPDATE grade_change_request SET status = ?, decided_by = ?, decided_at = now(), decision_note = ? WHERE id = ?")
                .params(approve ? "APPROVED" : "DENIED", currentUser.id(), note, id).update();
        long studentId = jdbc.sql("SELECT student_id FROM enrollment WHERE id = ?").param(gc.enrollmentId()).query(Long.class).single();
        if (approve) {
            jdbc.sql("UPDATE enrollment SET grade = ?, grade_posted_at = now(), updated_at = now() WHERE id = ?")
                    .params(gc.newGrade(), gc.enrollmentId()).update();
            students.findById(studentId).ifPresent(statusService::evaluateAcademicStanding);
            long userId = jdbc.sql("SELECT user_id FROM student WHERE id = ?").param(studentId).query(Long.class).single();
            notifications.notify(userId, "GRADE_POSTED", "Grade changed for " + gc.section(),
                    "Your grade changed from " + gc.oldGrade() + " to " + gc.newGrade() + ".", "/grades");
        }
        long requester = jdbc.sql("SELECT requested_by FROM grade_change_request WHERE id = ?").param(id).query(Long.class).single();
        notifications.notify(requester, "GRADE_CHANGE", "Grade change " + (approve ? "approved" : "denied"),
                gc.studentName() + ", " + gc.section() + ": " + gc.oldGrade() + " → " + gc.newGrade(), "/requests");
        return gradeChange(id);
    }

    private GradeChange gradeChange(long id) {
        return jdbc.sql(GC_SELECT + " WHERE r.id = ?").param(id).query(GradeChange.class).optional()
                .orElseThrow(() -> new NotFoundException("Grade change", id));
    }

    // ================================================================== attendance

    @Transactional(readOnly = true)
    public AttendanceSheet attendance(long sectionId, LocalDate date) {
        access.requireStaff(sectionId);
        Long sessionId = jdbc.sql("SELECT id FROM attendance_session WHERE section_id = ? AND session_date = ?")
                .params(sectionId, date).query(Long.class).optional().orElse(null);
        List<AttendanceEntry> entries = jdbc.sql("""
                SELECT st.id AS student_id, u.full_name AS student_name, COALESCE(r.status, 'PRESENT') AS status
                FROM enrollment e JOIN student st ON st.id = e.student_id JOIN app_user u ON u.id = st.user_id
                LEFT JOIN attendance_record r ON r.student_id = st.id AND r.session_id = CAST(? AS BIGINT)
                WHERE e.section_id = ? AND e.status IN ('ENROLLED', 'COMPLETED') ORDER BY u.full_name""")
                .params(sessionId, sectionId).query(AttendanceEntry.class).list();
        return new AttendanceSheet(sectionId, date, sessionId != null, entries);
    }

    /** ATT-01: one sheet per class and date; only enrolled students; date not in the future. */
    @Transactional
    public AttendanceSheet recordAttendance(long sectionId, LocalDate date, List<AttendanceEntry> entries) {
        ClassSection s = access.requireStaff(sectionId);
        if (date.isAfter(LocalDate.now(clock))) throw new BusinessRuleException("ATT-01", "Attendance cannot be taken for a future date");
        if (date.isBefore(s.getTerm().getStartDate()) || date.isAfter(s.getTerm().getEndDate())) {
            throw new BusinessRuleException("ATT-01", "The date is outside " + s.getTerm().getName());
        }
        Set<Long> roster = new HashSet<>(jdbc.sql("SELECT student_id FROM enrollment WHERE section_id = ? AND status IN ('ENROLLED','COMPLETED')")
                .param(sectionId).query(Long.class).list());
        long sessionId = jdbc.sql("""
                INSERT INTO attendance_session (section_id, session_date) VALUES (?, ?)
                ON CONFLICT (section_id, session_date) DO UPDATE SET session_date = EXCLUDED.session_date RETURNING id""")
                .params(sectionId, date).query(Long.class).single();
        for (AttendanceEntry e : entries) {
            if (!roster.contains(e.studentId())) throw new BusinessRuleException("ATT-01", "Student " + e.studentId() + " is not in this class");
            if (!List.of("PRESENT", "LATE", "ABSENT", "EXCUSED").contains(e.status())) {
                throw new BusinessRuleException("ATT-01", "Unknown attendance status " + e.status());
            }
            jdbc.sql("""
                    INSERT INTO attendance_record (session_id, student_id, status) VALUES (?, ?, ?)
                    ON CONFLICT (session_id, student_id) DO UPDATE SET status = EXCLUDED.status""")
                    .params(sessionId, e.studentId(), e.status()).update();
        }
        return attendance(sectionId, date);
    }

    /** ATT-02: attendance rate per student; below the configured percentage counts as at risk. */
    public List<AttendanceSummary> attendanceSummary(long sectionId) {
        access.requireStaff(sectionId);
        BigDecimal threshold = BigDecimal.valueOf(settings.getInt(SettingKey.ATTENDANCE_RISK_PERCENT));
        return jdbc.sql("""
                SELECT v.student_id, u.full_name AS student_name, v.sessions, v.attended, v.rate
                FROM v_attendance_rate v JOIN student st ON st.id = v.student_id JOIN app_user u ON u.id = st.user_id
                WHERE v.section_id = ? ORDER BY v.rate, u.full_name""").param(sectionId)
                .query((rs, i) -> new AttendanceSummary(rs.getLong(1), rs.getString(2), rs.getInt(3), rs.getInt(4),
                        rs.getBigDecimal(5), rs.getBigDecimal(5).compareTo(threshold) < 0)).list();
    }

    public List<LocalDate> attendanceDates(long sectionId) {
        access.requireStaff(sectionId);
        return jdbc.sql("SELECT session_date FROM attendance_session WHERE section_id = ? ORDER BY session_date DESC")
                .param(sectionId).query(LocalDate.class).list();
    }

    private Map<Long, BigDecimal> attendanceRates(long sectionId) {
        Map<Long, BigDecimal> out = new HashMap<>();
        jdbc.sql("SELECT student_id, rate FROM v_attendance_rate WHERE section_id = ?").param(sectionId)
                .query((rs, i) -> out.put(rs.getLong(1), rs.getBigDecimal(2))).list();
        return out;
    }

    // ================================================================== announcements

    private static final String ANN_SELECT = """
            SELECT a.id, a.section_id, c.code || '-' || cs.section_code AS section, a.title, a.body, u.full_name AS author, a.created_at
            FROM announcement a JOIN class_section cs ON cs.id = a.section_id JOIN course c ON c.id = cs.course_id
            JOIN app_user u ON u.id = a.author_id
            """;

    public List<Announcement> announcements(long sectionId) {
        access.requireMember(sectionId);
        return jdbc.sql(ANN_SELECT + " WHERE a.section_id = ? ORDER BY a.created_at DESC").param(sectionId).query(Announcement.class).list();
    }

    /** Latest announcements across the caller's classes (dashboard). */
    public List<Announcement> myAnnouncements() {
        long me = currentUser.id();
        return jdbc.sql(ANN_SELECT + """
                 WHERE cs.instructor_id = :me OR EXISTS (
                    SELECT 1 FROM enrollment e JOIN student st ON st.id = e.student_id
                    WHERE e.section_id = a.section_id AND st.user_id = :me AND e.status = 'ENROLLED')
                ORDER BY a.created_at DESC LIMIT 5""").param("me", me).query(Announcement.class).list();
    }

    /** ANN-01: the instructor posts; every enrolled student is notified (NTF preferences apply). */
    @Transactional
    public Announcement announce(long sectionId, NewAnnouncement r) {
        ClassSection s = access.requireStaff(sectionId);
        if (r.title() == null || r.title().isBlank() || r.body() == null || r.body().isBlank()) {
            throw new BusinessRuleException("ANN-01", "An announcement needs a title and a message");
        }
        long id = jdbc.sql("INSERT INTO announcement (section_id, author_id, title, body) VALUES (?, ?, ?, ?) RETURNING id")
                .params(sectionId, currentUser.id(), r.title().trim(), r.body().trim()).query(Long.class).single();
        jdbc.sql("""
                SELECT st.user_id FROM enrollment e JOIN student st ON st.id = e.student_id
                WHERE e.section_id = ? AND e.status = 'ENROLLED'""").param(sectionId).query(Long.class).list()
                .forEach(u -> notifications.notify(u, "ANNOUNCEMENT", s.label() + ": " + r.title().trim(),
                        r.body().length() > 140 ? r.body().substring(0, 137) + "…" : r.body(), "/classes/" + sectionId));
        return jdbc.sql(ANN_SELECT + " WHERE a.id = ?").param(id).query(Announcement.class).single();
    }

    @Transactional
    public void deleteAnnouncement(long id) {
        long sectionId = jdbc.sql("SELECT section_id FROM announcement WHERE id = ?").param(id).query(Long.class)
                .optional().orElseThrow(() -> new NotFoundException("Announcement", id));
        access.requireStaff(sectionId);
        jdbc.sql("DELETE FROM announcement WHERE id = ?").param(id).update();
    }

    // ================================================================== evaluations

    /** EVL-01: open from three weeks before the term ends until 60 days after, once per class. */
    public List<PendingEvaluation> pendingEvaluations() {
        long studentId = access.currentStudent().orElseThrow(() -> new ForbiddenException("Students only")).getId();
        LocalDate today = LocalDate.now(clock);
        return jdbc.sql("""
                SELECT cs.id AS section_id, c.code || '-' || cs.section_code || ' ' || t.code AS section, c.title AS course_title,
                       u.full_name AS instructor, t.end_date + :after AS closes_on
                FROM enrollment e JOIN class_section cs ON cs.id = e.section_id JOIN course c ON c.id = cs.course_id
                JOIN term t ON t.id = cs.term_id LEFT JOIN app_user u ON u.id = cs.instructor_id
                WHERE e.student_id = :student AND e.status IN ('ENROLLED','COMPLETED')
                  AND :today BETWEEN t.end_date - :before AND t.end_date + :after
                  AND NOT EXISTS (SELECT 1 FROM evaluation_submission x WHERE x.section_id = cs.id AND x.student_id = :student)
                ORDER BY t.end_date, c.code""")
                .param("student", studentId).param("today", today)
                .param("before", EVALUATION_OPENS_DAYS_BEFORE_END).param("after", EVALUATION_CLOSES_DAYS_AFTER_END)
                .query(PendingEvaluation.class).list();
    }

    /** EVL-02: the response is stored with no link to the student; only the fact that they submitted is kept. */
    @Transactional
    public void submitEvaluation(long sectionId, EvaluationInput r) {
        boolean eligible = pendingEvaluations().stream().anyMatch(p -> p.sectionId() == sectionId);
        if (!eligible) throw new BusinessRuleException("EVL-01", "This class is not open for evaluation, or you already evaluated it");
        for (int v : new int[]{r.ratingCourse(), r.ratingInstructor(), r.ratingWorkload()}) {
            if (v < 1 || v > 5) throw new BusinessRuleException("EVL-02", "Ratings go from 1 to 5");
        }
        long studentId = access.currentStudent().orElseThrow().getId();
        jdbc.sql("INSERT INTO evaluation_submission (section_id, student_id) VALUES (?, ?)").params(sectionId, studentId).update();
        String comment = r.comment() == null || r.comment().isBlank() ? null : r.comment().trim();
        jdbc.sql("INSERT INTO evaluation_response (section_id, rating_course, rating_instructor, rating_workload, comment) VALUES (?, ?, ?, ?, ?)")
                .params(sectionId, r.ratingCourse(), r.ratingInstructor(), r.ratingWorkload(), comment).update();
    }

    /** EVL-03: instructor and registrar see averages and comments once enough students responded. */
    public EvaluationResults evaluationResults(long sectionId) {
        ClassSection s = access.requireStaff(sectionId);
        record Agg(long responses, BigDecimal avgCourse, BigDecimal avgInstructor, BigDecimal avgWorkload) {}
        Agg a = jdbc.sql("""
                SELECT count(*) AS responses, round(avg(rating_course), 2) AS avg_course, round(avg(rating_instructor), 2) AS avg_instructor,
                       round(avg(rating_workload), 2) AS avg_workload FROM evaluation_response WHERE section_id = ?""")
                .param(sectionId).query(Agg.class).single();
        long enrolled = jdbc.sql("SELECT count(*) FROM enrollment WHERE section_id = ? AND status IN ('ENROLLED','COMPLETED')")
                .param(sectionId).query(Long.class).single();
        boolean visible = a.responses() >= EVALUATION_MIN_RESPONSES;
        List<String> comments = visible
                ? jdbc.sql("SELECT comment FROM evaluation_response WHERE section_id = ? AND comment IS NOT NULL ORDER BY random()")
                        .param(sectionId).query(String.class).list()
                : List.of();
        return new EvaluationResults(sectionId, s.label(), a.responses(), enrolled, visible,
                visible ? a.avgCourse() : null, visible ? a.avgInstructor() : null, visible ? a.avgWorkload() : null, comments,
                visible ? null : "Results appear once at least " + EVALUATION_MIN_RESPONSES + " students respond, to keep answers anonymous.");
    }
}
