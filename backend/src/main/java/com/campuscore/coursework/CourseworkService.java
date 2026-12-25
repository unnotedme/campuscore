package com.campuscore.coursework;

import com.campuscore.catalog.ClassSection;
import com.campuscore.common.BusinessRuleException;
import com.campuscore.common.CurrentUser;
import com.campuscore.common.ForbiddenException;
import com.campuscore.common.NotFoundException;
import com.campuscore.coursework.CourseworkDtos.*;
import com.campuscore.enrollment.Enrollment;
import com.campuscore.enrollment.EnrollmentRepository;
import com.campuscore.enrollment.EnrollmentStatus;
import com.campuscore.notification.NotificationService;
import com.campuscore.student.Student;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/** Course materials, assignments/tests and submissions (CWK-01 … CWK-04). */
@Service
public class CourseworkService {
    private final CourseMaterialRepository materials;
    private final AssignmentRepository assignments;
    private final SubmissionRepository submissions;
    private final EnrollmentRepository enrollments;
    private final SectionAccess access;
    private final CurrentUser currentUser;
    private final NotificationService notifications;
    private final Clock clock;
    private final com.campuscore.storage.FileStorage storage;

    public CourseworkService(CourseMaterialRepository materials, AssignmentRepository assignments,
                             SubmissionRepository submissions, EnrollmentRepository enrollments, SectionAccess access,
                             CurrentUser currentUser, NotificationService notifications, Clock clock,
                             com.campuscore.storage.FileStorage storage) {
        this.storage = storage;
        this.materials = materials;
        this.assignments = assignments;
        this.submissions = submissions;
        this.enrollments = enrollments;
        this.access = access;
        this.currentUser = currentUser;
        this.notifications = notifications;
        this.clock = clock;
    }

    public record FileDownload(String fileName, String contentType, byte[] data) {}

    // ---------------------------------------------------------------- materials (CWK-01)
    @Transactional(readOnly = true)
    public List<MaterialDto> materials(long sectionId) {
        access.requireMember(sectionId);
        return materials.listForSection(sectionId);
    }

    @Transactional
    public MaterialDto upload(long sectionId, String title, String description, MultipartFile file) {
        access.requireStaff(sectionId);
        if (title == null || title.isBlank()) throw new IllegalArgumentException("title is required");
        CourseMaterial m = materials.save(new CourseMaterial(sectionId, title.trim(), description,
                file == null ? null : file.getOriginalFilename(), file == null ? null : file.getContentType(),
                bytes(file), currentUser.id(), clock.instant()));
        if (storage.external() && m.getData() != null) {
            String key = "materials/" + sectionId + "/" + java.util.UUID.randomUUID();
            storage.put(key, m.getData(), m.getContentType());
            m.movedToStorage(key);
        }
        return new MaterialDto(m.getId(), sectionId, m.getTitle(), m.getDescription(), m.getFileName(),
                m.getContentType(), m.getSizeBytes(), m.getUploadedAt());
    }

    @Transactional(readOnly = true)
    public FileDownload downloadMaterial(long id) {
        CourseMaterial m = materials.findById(id).orElseThrow(() -> new NotFoundException("Material", id));
        access.requireMember(m.getSectionId());
        if (!m.hasFile()) throw new NotFoundException("File for material", id);
        return new FileDownload(m.getFileName(), m.getContentType(), m.getData() != null ? m.getData() : storage.get(m.getStorageKey()));
    }

    @Transactional
    public void deleteMaterial(long id) {
        CourseMaterial m = materials.findById(id).orElseThrow(() -> new NotFoundException("Material", id));
        access.requireStaff(m.getSectionId());
        storage.deleteAfterCommit(m.getStorageKey());
        materials.delete(m);
    }

    // ---------------------------------------------------------------- assignments (CWK-02)
    @Transactional(readOnly = true)
    public List<AssignmentDto> assignments(long sectionId) {
        ClassSection section = access.requireMember(sectionId);
        List<Assignment> list = assignments.findBySectionIdOrderByDueAtAsc(sectionId);
        Optional<Student> student = access.currentStudent();
        if (student.isPresent()) {
            Map<Long, Submission> mine = mySubmissions(student.get().getId(), list);
            return list.stream().map(a -> toDto(a, mine.get(a.getId()), null, null)).toList();
        }
        boolean staff = currentUser.isAdmin() || section.isTaughtBy(currentUser.id());
        return list.stream().map(a -> staff
                ? toDto(a, null, submissions.countByAssignmentId(a.getId()), submissions.countByAssignmentIdAndGradedAtIsNull(a.getId()))
                : toDto(a, null, null, null)).toList();
    }

    @Transactional
    public AssignmentDto createAssignment(long sectionId, AssignmentRequest r) {
        ClassSection section = access.requireStaff(sectionId);
        Assignment a = new Assignment(section, currentUser.id(), clock.instant());
        apply(a, r);
        a = assignments.save(a);
        for (Enrollment e : enrollments.findRoster(sectionId, List.of(EnrollmentStatus.ENROLLED))) {
            notifications.notify(e.getStudent().getUser().getId(), "NEW_ASSIGNMENT",
                    "New " + a.getType().name().toLowerCase() + " in " + section.label() + ": " + a.getTitle(),
                    "Due " + a.getDueAt(), "/classes/" + sectionId);
        }
        return toDto(a, null, 0L, 0L);
    }

    @Transactional
    public AssignmentDto updateAssignment(long id, AssignmentRequest r) {
        Assignment a = assignment(id);
        access.requireStaff(a.getSection().getId());
        apply(a, r);
        return toDto(a, null, submissions.countByAssignmentId(id), submissions.countByAssignmentIdAndGradedAtIsNull(id));
    }

    @Transactional
    public void deleteAssignment(long id) {
        Assignment a = assignment(id);
        access.requireStaff(a.getSection().getId());
        if (submissions.countByAssignmentId(id) > 0) {
            throw new BusinessRuleException("CWK-02", "Assignments with submissions cannot be deleted");
        }
        assignments.delete(a);
    }

    private void apply(Assignment a, AssignmentRequest r) {
        a.setTitle(r.title().trim());
        a.setDescription(r.description());
        a.setType(r.type());
        a.setDueAt(r.dueAt());
        a.setMaxPoints(r.maxPoints());
    }

    // ---------------------------------------------------------------- submissions (CWK-03 / CWK-04)
    @Transactional
    public SubmissionDto submit(long assignmentId, String content, MultipartFile file) {
        Assignment a = assignment(assignmentId);
        Student student = access.currentStudent().orElseThrow(() -> new ForbiddenException("Only students submit work"));
        Enrollment seat = access.currentStudentSeat(a.getSection().getId())
                .orElseThrow(() -> new ForbiddenException("You are not enrolled in " + a.getSection().label()));
        if (seat.getStatus() != EnrollmentStatus.ENROLLED) {
            throw new BusinessRuleException("CWK-03", "Submissions are closed for completed classes");
        }
        if ((content == null || content.isBlank()) && (file == null || file.isEmpty())) {
            throw new BusinessRuleException("CWK-03", "Add some text or attach a file");
        }
        Submission s = submissions.findByAssignmentIdAndStudentId(assignmentId, student.getId())
                .orElseGet(() -> new Submission(a, student));
        if (s.isGraded()) throw new BusinessRuleException("CWK-03", "This submission has already been graded");
        String oldKey = s.getStorageKey();
        s.submit(content, file == null ? null : file.getOriginalFilename(),
                file == null ? null : file.getContentType(), bytes(file), clock.instant());
        if (storage.external() && s.getData() != null) {
            String key = "submissions/" + assignmentId + "/" + student.getId() + "-" + java.util.UUID.randomUUID();
            storage.put(key, s.getData(), s.getContentType());
            s.movedToStorage(key);
            storage.deleteAfterCommit(oldKey);     // the replaced file, if there was one
        }
        return SubmissionDto.of(submissions.save(s));
    }

    @Transactional(readOnly = true)
    public List<SubmissionDto> submissions(long assignmentId) {
        Assignment a = assignment(assignmentId);
        access.requireStaff(a.getSection().getId());
        return submissions.findByAssignmentIdOrderBySubmittedAtAsc(assignmentId).stream().map(SubmissionDto::of).toList();
    }

    @Transactional
    public SubmissionDto score(long submissionId, ScoreRequest r) {
        Submission s = submissions.findById(submissionId).orElseThrow(() -> new NotFoundException("Submission", submissionId));
        access.requireStaff(s.getAssignment().getSection().getId());
        if (r.score().compareTo(s.getAssignment().getMaxPoints()) > 0) {
            throw new BusinessRuleException("CWK-04", "Score cannot exceed " + s.getAssignment().getMaxPoints());
        }
        s.grade(r.score(), r.feedback(), clock.instant());
        notifications.notify(s.getStudent().getUser().getId(), "SCORE_POSTED",
                s.getAssignment().getTitle() + " graded",
                "You scored " + r.score().stripTrailingZeros().toPlainString() + " / "
                        + s.getAssignment().getMaxPoints().stripTrailingZeros().toPlainString() + ".",
                "/classes/" + s.getAssignment().getSection().getId());
        return SubmissionDto.of(s);
    }

    @Transactional(readOnly = true)
    public FileDownload downloadSubmission(long submissionId) {
        Submission s = submissions.findById(submissionId).orElseThrow(() -> new NotFoundException("Submission", submissionId));
        boolean owner = access.currentStudent().map(st -> st.getId().equals(s.getStudent().getId())).orElse(false);
        if (!owner) access.requireStaff(s.getAssignment().getSection().getId());
        if (!s.hasFile()) throw new NotFoundException("File for submission", submissionId);
        return new FileDownload(s.getFileName(), s.getContentType(), s.getData() != null ? s.getData() : storage.get(s.getStorageKey()));
    }

    // ---------------------------------------------------------------- cross-class views (dashboard, calendar, AI)
    /** Assignments due in [from, to] across the student's enrolled classes, with their submission state. */
    @Transactional(readOnly = true)
    public List<AssignmentDto> upcomingForStudent(long studentId, Instant from, Instant to) {
        List<Long> sectionIds = enrollments.findAllActiveForStudent(studentId).stream()
                .filter(e -> e.getStatus() == EnrollmentStatus.ENROLLED)
                .map(e -> e.getSection().getId()).toList();
        if (sectionIds.isEmpty()) return List.of();
        List<Assignment> list = assignments.findDueBetween(sectionIds, from, to);
        Map<Long, Submission> mine = mySubmissions(studentId, list);
        return list.stream().map(a -> toDto(a, mine.get(a.getId()), null, null)).toList();
    }

    @Transactional(readOnly = true)
    public List<AssignmentDto> forSections(Collection<Long> sectionIds, Instant from, Instant to) {
        if (sectionIds.isEmpty()) return List.of();
        return assignments.findDueBetween(sectionIds, from, to).stream()
                .map(a -> toDto(a, null, submissions.countByAssignmentId(a.getId()),
                        submissions.countByAssignmentIdAndGradedAtIsNull(a.getId())))
                .toList();
    }

    public Instant now() { return clock.instant(); }
    public Instant daysFromNow(long days) { return clock.instant().plus(Duration.ofDays(days)); }

    private Map<Long, Submission> mySubmissions(long studentId, List<Assignment> list) {
        if (list.isEmpty()) return Map.of();
        return submissions.findForStudent(studentId, list.stream().map(Assignment::getId).toList()).stream()
                .collect(Collectors.toMap(s -> s.getAssignment().getId(), Function.identity()));
    }

    private AssignmentDto toDto(Assignment a, Submission mine, Long count, Long ungraded) {
        return new AssignmentDto(a.getId(), a.getSection().getId(), a.getSection().label(),
                a.getSection().getCourse().getTitle(), a.getTitle(), a.getDescription(), a.getType(), a.getDueAt(),
                a.getMaxPoints(), mine == null ? null : SubmissionDto.of(mine), count, ungraded);
    }

    private Assignment assignment(long id) {
        return assignments.findById(id).orElseThrow(() -> new NotFoundException("Assignment", id));
    }

    private static byte[] bytes(MultipartFile file) {
        if (file == null || file.isEmpty()) return null;
        try {
            return file.getBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
