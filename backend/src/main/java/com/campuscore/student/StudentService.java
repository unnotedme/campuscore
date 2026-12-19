package com.campuscore.student;

import com.campuscore.auth.AppUser;
import com.campuscore.auth.AppUserRepository;
import com.campuscore.auth.Role;
import com.campuscore.catalog.AcademicProgram;
import com.campuscore.catalog.AcademicProgramRepository;
import com.campuscore.common.BusinessRuleException;
import com.campuscore.common.NotFoundException;
import com.campuscore.grades.AcademicRecordRepository;
import com.campuscore.student.StudentDtos.*;
import jakarta.persistence.criteria.Predicate;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Registration and profile management (REG-01 … REG-05). */
@Service
public class StudentService {
    private final StudentRepository students;
    private final StudentStatusHistoryRepository history;
    private final AcademicProgramRepository programs;
    private final AppUserRepository users;
    private final AcademicRecordRepository records;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;

    public StudentService(StudentRepository students, StudentStatusHistoryRepository history,
                          AcademicProgramRepository programs, AppUserRepository users,
                          AcademicRecordRepository records, PasswordEncoder passwordEncoder, Clock clock) {
        this.students = students;
        this.history = history;
        this.programs = programs;
        this.users = users;
        this.records = records;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
    }

    /** REG-01 / REG-03 */
    @Transactional
    public Student createApplicant(AppUser user, LocalDate dateOfBirth, Long programId) {
        Student s = new Student(user, "S" + students.nextStudentNumber());
        s.setDateOfBirth(dateOfBirth);
        if (programId != null) s.setProgram(program(programId));
        s = students.save(s);
        history.save(new StudentStatusHistory(s.getId(), null, StudentStatus.APPLICANT, "Registration",
                user.getId(), clock.instant()));
        return s;
    }

    @Transactional
    public StudentDto adminCreate(AdminCreateRequest r) {
        String email = r.email().trim().toLowerCase();
        if (users.existsByEmailIgnoreCase(email)) {
            throw new BusinessRuleException("REG-02", "An account with this e-mail already exists");
        }
        AppUser user = users.save(new AppUser(email, passwordEncoder.encode(r.initialPassword()), r.fullName().trim(), Role.STUDENT));
        return toDto(createApplicant(user, r.dateOfBirth(), r.programId()));
    }

    @Transactional(readOnly = true)
    public long studentIdForUser(long userId) {
        return students.findByUserId(userId)
                .orElseThrow(() -> new NotFoundException("Student record for user", userId))
                .getId();
    }

    @Transactional(readOnly = true)
    public StudentDto get(long studentId) {
        return toDto(find(studentId));
    }

    /** REG-04: students may only change their contact details. */
    @Transactional
    public StudentDto updateContact(long studentId, UpdateContactRequest r) {
        Student s = find(studentId);
        s.setPhone(blankToNull(r.phone()));
        s.setAddress(blankToNull(r.address()));
        return toDto(s);
    }

    @Transactional
    public StudentDto adminUpdate(long studentId, AdminUpdateRequest r) {
        Student s = find(studentId);
        if (r.fullName() != null && !r.fullName().isBlank()) s.getUser().setFullName(r.fullName().trim());
        if (r.dateOfBirth() != null) s.setDateOfBirth(r.dateOfBirth());
        if (r.phone() != null) s.setPhone(blankToNull(r.phone()));
        if (r.address() != null) s.setAddress(blankToNull(r.address()));
        if (r.programId() != null) s.setProgram(program(r.programId()));
        return toDto(s);
    }

    /** REG-05 */
    @Transactional(readOnly = true)
    public List<StudentDto> search(String q, StudentStatus status, Long programId) {
        Specification<Student> spec = (root, query, cb) -> {
            List<Predicate> p = new ArrayList<>();
            if (q != null && !q.isBlank()) {
                String like = "%" + q.trim().toLowerCase() + "%";
                var user = root.join("user");
                p.add(cb.or(cb.like(cb.lower(user.get("fullName")), like),
                        cb.like(cb.lower(user.get("email")), like),
                        cb.like(cb.lower(root.get("studentNumber")), like)));
            }
            if (status != null) p.add(cb.equal(root.get("status"), status));
            if (programId != null) p.add(cb.equal(root.get("program").get("id"), programId));
            return cb.and(p.toArray(Predicate[]::new));
        };
        return students.findAll(spec, Sort.by("studentNumber")).stream().map(this::toDto).toList();
    }

    @Transactional(readOnly = true)
    public List<StatusHistoryDto> history(long studentId) {
        find(studentId);
        return history.findByStudentIdOrderByChangedAtDesc(studentId).stream()
                .map(h -> new StatusHistoryDto(h.getFromStatus(), h.getToStatus(), h.getReason(),
                        h.getChangedBy() == null ? "System"
                                : users.findById(h.getChangedBy()).map(AppUser::getFullName).orElse("Unknown"),
                        h.getChangedAt()))
                .toList();
    }

    StudentDto toDto(Student s) {
        var gpa = records.summary(s.getId());
        AcademicProgram p = s.getProgram();
        return new StudentDto(s.getId(), s.getStudentNumber(), s.getUser().getId(), s.getUser().getFullName(),
                s.getUser().getEmail(), s.getDateOfBirth(), s.getPhone(), s.getAddress(),
                p == null ? null : p.getId(), p == null ? null : p.getCode(), p == null ? null : p.getName(),
                s.getStatus(), s.getAdmittedOn(), gpa.gpa(), gpa.unitsEarned());
    }

    private Student find(long id) {
        return students.findById(id).orElseThrow(() -> new NotFoundException("Student", id));
    }

    private AcademicProgram program(long id) {
        AcademicProgram p = programs.findById(id).orElseThrow(() -> new NotFoundException("Program", id));
        if (!p.isActive()) throw new BusinessRuleException("CAT-01", "Program " + p.getCode() + " is not accepting students");
        return p;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
