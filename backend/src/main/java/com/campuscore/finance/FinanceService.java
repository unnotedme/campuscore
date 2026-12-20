package com.campuscore.finance;

import com.campuscore.common.BusinessRuleException;
import com.campuscore.common.CurrentUser;
import com.campuscore.restriction.RestrictionService;
import com.campuscore.student.StudentAccess;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Tuition and fees ledger (FIN-*). Records only: CampusCore never takes or moves money, it records
 * charges and payments that the bursar's office has already received.
 */
@Service
public class FinanceService {
    private static final Logger log = LoggerFactory.getLogger(FinanceService.class);

    public record Entry(long id, String termCode, String kind, String description, BigDecimal amount, LocalDate dueDate,
                        Instant createdAt, String createdBy) {}
    public record Account(long studentId, String studentName, BigDecimal balance, BigDecimal pastDue, LocalDate nextDueDate,
                          List<Entry> entries) {}
    public record NewEntry(String kind, String description, BigDecimal amount, Long termId, LocalDate dueDate) {}
    public record Rate(long id, long termId, String termCode, String degreeLevel, BigDecimal perUnit, BigDecimal flatFee, LocalDate dueDate) {}
    public record NewRate(long termId, String degreeLevel, BigDecimal perUnit, BigDecimal flatFee, LocalDate dueDate) {}
    public record Balance(long studentId, String studentNumber, String studentName, BigDecimal balance, BigDecimal pastDue, boolean financialHold) {}

    private final JdbcClient jdbc;
    private final StudentAccess access;
    private final CurrentUser currentUser;
    private final RestrictionService restrictions;
    private final Clock clock;
    private final jakarta.persistence.EntityManager entityManager;

    public FinanceService(JdbcClient jdbc, StudentAccess access, CurrentUser currentUser, RestrictionService restrictions, Clock clock,
                          jakarta.persistence.EntityManager entityManager) {
        this.entityManager = entityManager;
        this.jdbc = jdbc;
        this.access = access;
        this.currentUser = currentUser;
        this.restrictions = restrictions;
        this.clock = clock;
    }

    public Account account(long studentId) {
        access.requireView(studentId);
        if (currentUser.isProfessor()) throw new com.campuscore.common.ForbiddenException("Instructors cannot see student accounts");
        List<Entry> entries = jdbc.sql("""
                SELECT a.id, t.code AS term_code, a.kind, a.description, a.amount, a.due_date, a.created_at, u.full_name AS created_by
                FROM account_entry a LEFT JOIN term t ON t.id = a.term_id LEFT JOIN app_user u ON u.id = a.created_by
                WHERE a.student_id = ? ORDER BY a.created_at, a.id""").param(studentId).query(Entry.class).list();
        record Totals(BigDecimal balance, BigDecimal pastDue) {}
        Totals t = jdbc.sql("SELECT balance, past_due FROM v_account_balance WHERE student_id = ?").param(studentId).query(Totals.class).single();
        LocalDate next = entries.stream().filter(e -> e.dueDate() != null && !e.dueDate().isBefore(LocalDate.now(clock)))
                .map(Entry::dueDate).min(LocalDate::compareTo).orElse(null);
        String name = jdbc.sql("SELECT u.full_name FROM student s JOIN app_user u ON u.id = s.user_id WHERE s.id = ?")
                .param(studentId).query(String.class).single();
        return new Account(studentId, name, t.balance(), t.pastDue(), t.balance().signum() > 0 ? next : null, entries);
    }

    /** FIN-02: the bursar records a payment, fee or adjustment; the financial hold is re-checked (HLD-03). */
    @Transactional
    public Account record(long studentId, NewEntry r) {
        if (!currentUser.isAdmin()) throw new com.campuscore.common.ForbiddenException("Only the registrar/bursar records account entries");
        if (!List.of("FEE", "PAYMENT", "ADJUSTMENT").contains(r.kind())) {
            throw new BusinessRuleException("FIN-02", "Choose fee, payment or adjustment (tuition is assessed automatically)");
        }
        if (r.amount() == null || r.amount().signum() == 0) throw new BusinessRuleException("FIN-02", "Enter a non-zero amount");
        if (r.description() == null || r.description().isBlank()) throw new BusinessRuleException("FIN-02", "Add a description");
        BigDecimal amount = switch (r.kind()) {
            case "PAYMENT" -> r.amount().abs().negate();
            case "FEE" -> r.amount().abs();
            default -> r.amount();
        };
        jdbc.sql("INSERT INTO account_entry (student_id, term_id, kind, description, amount, due_date, created_by) VALUES (?, ?, ?, ?, ?, ?, ?)")
                .params(studentId, r.termId(), r.kind(), r.description().trim(), amount, r.dueDate(), currentUser.id()).update();
        restrictions.syncFinancialHold(studentId);
        return account(studentId);
    }

    /**
     * FIN-03: (re)assesses tuition for one student and term from their enrolled units and the term's rate.
     * One tuition line per student and term, updated in place; no rate means nothing to assess.
     */
    @Transactional
    public void assess(long studentId, long termId) {
        record Calc(int units, BigDecimal perUnit, BigDecimal flatFee, LocalDate dueDate, String termCode) {}
        Calc c = jdbc.sql("""
                SELECT COALESCE((SELECT sum(co.units) FROM enrollment e JOIN class_section cs ON cs.id = e.section_id
                                 JOIN course co ON co.id = cs.course_id
                                 WHERE e.student_id = :s AND cs.term_id = :t AND e.status IN ('ENROLLED','COMPLETED')), 0) AS units,
                       r.per_unit, r.flat_fee, r.due_date, t.code AS term_code
                FROM student st JOIN academic_program p ON p.id = st.program_id
                JOIN tuition_rate r ON r.degree_level = p.degree_level AND r.term_id = :t JOIN term t ON t.id = :t
                WHERE st.id = :s""").param("s", studentId).param("t", termId).query(Calc.class).optional().orElse(null);
        if (c == null) return;
        if (c.units() == 0) {
            jdbc.sql("DELETE FROM account_entry WHERE student_id = ? AND term_id = ? AND kind = 'TUITION'").params(studentId, termId).update();
            return;
        }
        BigDecimal amount = c.perUnit().multiply(BigDecimal.valueOf(c.units())).add(c.flatFee());
        jdbc.sql("""
                INSERT INTO account_entry (student_id, term_id, kind, description, amount, due_date)
                VALUES (?, ?, 'TUITION', ?, ?, ?)
                ON CONFLICT (student_id, term_id) WHERE kind = 'TUITION'
                DO UPDATE SET amount = EXCLUDED.amount, description = EXCLUDED.description, due_date = EXCLUDED.due_date""")
                .params(studentId, termId, "Tuition " + c.termCode() + " (" + c.units() + " units)", amount, c.dueDate()).update();
    }

    @Transactional
    public int assessTerm(long termId) {
        List<Long> ids = jdbc.sql("""
                SELECT DISTINCT e.student_id FROM enrollment e JOIN class_section cs ON cs.id = e.section_id
                WHERE cs.term_id = ? AND e.status IN ('ENROLLED','COMPLETED')""").param(termId).query(Long.class).list();
        ids.forEach(id -> assess(id, termId));
        return ids.size();
    }

    /** FIN-03: tuition follows the student's enrolled units. JPA changes are flushed so the SQL below sees them. */
    @org.springframework.context.event.EventListener
    public void onSeatChanged(com.campuscore.enrollment.SeatChangedEvent e) {
        entityManager.flush();
        assess(e.studentId(), e.termId());
    }

    public List<Rate> rates() {
        return jdbc.sql("""
                SELECT r.id, r.term_id, t.code AS term_code, r.degree_level, r.per_unit, r.flat_fee, r.due_date
                FROM tuition_rate r JOIN term t ON t.id = r.term_id ORDER BY t.start_date DESC, r.degree_level""").query(Rate.class).list();
    }

    @Transactional
    public List<Rate> saveRate(NewRate r) {
        if (r.perUnit() == null || r.perUnit().signum() < 0 || (r.flatFee() != null && r.flatFee().signum() < 0)) {
            throw new BusinessRuleException("FIN-01", "Rates cannot be negative");
        }
        jdbc.sql("""
                INSERT INTO tuition_rate (term_id, degree_level, per_unit, flat_fee, due_date) VALUES (?, ?, ?, ?, ?)
                ON CONFLICT (term_id, degree_level) DO UPDATE SET per_unit = EXCLUDED.per_unit, flat_fee = EXCLUDED.flat_fee,
                    due_date = EXCLUDED.due_date""")
                .params(r.termId(), r.degreeLevel(), r.perUnit(), r.flatFee() == null ? BigDecimal.ZERO : r.flatFee(), r.dueDate()).update();
        return rates();
    }

    public List<Balance> balances() {
        return jdbc.sql("""
                SELECT s.id AS student_id, s.student_number, u.full_name AS student_name, b.balance, b.past_due,
                       EXISTS (SELECT 1 FROM student_hold h WHERE h.student_id = s.id AND h.hold_type = 'FINANCIAL' AND h.released_at IS NULL) AS financial_hold
                FROM v_account_balance b JOIN student s ON s.id = b.student_id JOIN app_user u ON u.id = s.user_id
                ORDER BY b.past_due DESC, b.balance DESC, u.full_name""").query(Balance.class).list();
    }

    /** HLD-03: nightly, place or release automatic financial holds as balances fall due. */
    @Scheduled(cron = "${campuscore.finance.hold-cron:0 15 2 * * *}")
    public int syncAllFinancialHolds() {
        int changed = 0;
        for (Long id : jdbc.sql("SELECT id FROM student").query(Long.class).list()) {
            if (restrictions.syncFinancialHold(id)) changed++;
        }
        if (changed > 0) log.info("Financial holds updated for {} student(s)", changed);
        return changed;
    }
}
