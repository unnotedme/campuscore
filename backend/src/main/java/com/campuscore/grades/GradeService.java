package com.campuscore.grades;

import com.campuscore.common.BusinessRuleException;
import com.campuscore.common.ForbiddenException;
import com.campuscore.common.NotFoundException;
import com.campuscore.enrollment.Enrollment;
import com.campuscore.enrollment.EnrollmentRepository;
import com.campuscore.enrollment.EnrollmentStatus;
import com.campuscore.grades.GradeDtos.*;
import com.campuscore.notification.NotificationService;
import com.campuscore.student.Student;
import com.campuscore.student.StudentRepository;
import com.campuscore.student.StudentStatusService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.util.*;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class GradeService {
    private final EnrollmentRepository enrollments;
    private final GradeScaleRepository gradeScale;
    private final StudentRepository students;
    private final StudentStatusService statusService;
    private final NotificationService notifications;
    private final Clock clock;

    public GradeService(EnrollmentRepository enrollments, GradeScaleRepository gradeScale, StudentRepository students,
                        StudentStatusService statusService, NotificationService notifications, Clock clock) {
        this.enrollments = enrollments;
        this.gradeScale = gradeScale;
        this.students = students;
        this.statusService = statusService;
        this.notifications = notifications;
        this.clock = clock;
    }

    public List<GradeScale> scale() {
        return gradeScale.findAllByOrderBySortOrder();
    }

    /** GRD-02 then STS-06 once per affected student. */
    @Transactional
    public int postGrades(PostGradesRequest request, long actorUserId, boolean actorIsAdmin) {
        Map<String, GradeScale> scale = gradeScale.asMap();
        Set<Student> affected = new LinkedHashSet<>();
        for (GradeEntry entry : request.grades()) {
            String letter = entry.grade().trim().toUpperCase();
            GradeScale g = scale.get(letter);
            if (g == null || letter.equals("W")) {
                throw new BusinessRuleException("GRD-01", "'" + entry.grade() + "' is not a gradable value");
            }
            Enrollment e = enrollments.findById(entry.enrollmentId())
                    .orElseThrow(() -> new NotFoundException("Enrollment", entry.enrollmentId()));
            if (!actorIsAdmin && !e.getSection().isTaughtBy(actorUserId)) {
                throw new ForbiddenException("Only the instructor of " + e.getSection().label() + " can post grades");
            }
            if (e.getStatus() != EnrollmentStatus.ENROLLED && e.getStatus() != EnrollmentStatus.COMPLETED) {
                throw new BusinessRuleException("GRD-02", e.getStudent().getUser().getFullName()
                        + " is " + e.getStatus() + " in " + e.getSection().label() + " and cannot receive a grade");
            }
            if (!actorIsAdmin && e.getStatus() == EnrollmentStatus.COMPLETED
                    && e.getSection().getTerm().hasEndedBy(java.time.LocalDate.now(clock)) && !letter.equals(e.getGrade())) {
                throw new BusinessRuleException("GCR-01", e.getSection().getTerm().getName()
                        + " has ended: submit a grade change request to the registrar instead");
            }
            e.complete(letter, clock.instant());
            affected.add(e.getStudent());
            notifications.notify(e.getStudent().getUser().getId(), "GRADE_POSTED",
                    "Final grade posted for " + e.getSection().label(), "Your grade: " + letter, "/grades");
        }
        enrollments.flush();   // the standing check reads GPA through SQL
        affected.forEach(statusService::evaluateAcademicStanding);
        return request.grades().size();
    }

    /** GRD-03 / GRD-04 */
    @Transactional(readOnly = true)
    public Transcript transcript(long studentId) {
        Student s = students.findById(studentId).orElseThrow(() -> new NotFoundException("Student", studentId));
        Map<String, GradeScale> scale = gradeScale.asMap();
        List<Enrollment> rows = enrollments.findAllForStudent(studentId).stream()
                .filter(e -> e.getStatus() != EnrollmentStatus.DROPPED || e.getGrade() != null)
                .filter(e -> e.getStatus() != EnrollmentStatus.WAITLISTED)
                .toList();

        Map<Long, List<Enrollment>> byTerm = rows.stream().collect(Collectors.groupingBy(
                e -> e.getSection().getTerm().getId(), LinkedHashMap::new, Collectors.toList()));
        List<TermRecord> terms = new ArrayList<>();
        List<Enrollment> allGraded = new ArrayList<>();
        for (List<Enrollment> termRows : byTerm.values()) {
            var term = termRows.get(0).getSection().getTerm();
            List<CourseLine> lines = termRows.stream().map(e -> new CourseLine(e.getId(),
                    e.getSection().getCourse().getCode(), e.getSection().getCourse().getTitle(),
                    e.getSection().getCourse().getUnits(), e.getStatus(), e.getGrade(),
                    e.getGrade() == null ? null : scale.get(e.getGrade()).getPoints())).toList();
            List<Enrollment> graded = termRows.stream().filter(e -> e.getGrade() != null).toList();
            allGraded.addAll(graded);
            terms.add(new TermRecord(term.getCode(), term.getName(), lines,
                    unitsAttempted(graded, scale), unitsEarned(graded, scale), gpa(graded, scale)));
        }
        return new Transcript(s.getId(), s.getStudentNumber(), s.getUser().getFullName(),
                s.getProgram() == null ? null : s.getProgram().getName(), s.getStatus().name(), terms,
                unitsAttempted(allGraded, scale), unitsEarned(allGraded, scale), gpa(allGraded, scale));
    }

    /** GPA = Σ(points × units) / Σ(units) over grades that count in GPA (GRD-03). */
    public static BigDecimal gpa(Collection<Enrollment> graded, Map<String, GradeScale> scale) {
        BigDecimal quality = BigDecimal.ZERO;
        int units = 0;
        for (Enrollment e : graded) {
            GradeScale g = scale.get(e.getGrade());
            if (g == null || !g.isCountsInGpa()) continue;
            int u = e.getSection().getCourse().getUnits();
            quality = quality.add(g.getPoints().multiply(BigDecimal.valueOf(u)));
            units += u;
        }
        return units == 0 ? null : quality.divide(BigDecimal.valueOf(units), 2, RoundingMode.HALF_UP);
    }

    private static int unitsAttempted(Collection<Enrollment> graded, Map<String, GradeScale> scale) {
        return graded.stream().filter(e -> scale.get(e.getGrade()).isCountsInGpa())
                .mapToInt(e -> e.getSection().getCourse().getUnits()).sum();
    }

    private static int unitsEarned(Collection<Enrollment> graded, Map<String, GradeScale> scale) {
        return graded.stream().filter(e -> scale.get(e.getGrade()).isPassing())
                .mapToInt(e -> e.getSection().getCourse().getUnits()).sum();
    }
}
