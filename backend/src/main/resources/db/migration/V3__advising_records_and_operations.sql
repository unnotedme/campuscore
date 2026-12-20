-- V3: degree audit & planning, holds, overrides, appointments, advising, gradebook, grade changes,
-- attendance, announcements, course evaluations, tuition ledger, notification preferences,
-- calendar feeds, sign-in hardening, document verification, external file storage and an audit log.

-- ---------------------------------------------------------------- users
ALTER TABLE app_user DROP CONSTRAINT app_user_role_check;
ALTER TABLE app_user ADD CONSTRAINT app_user_role_check CHECK (role IN ('STUDENT', 'PROFESSOR', 'ADVISOR', 'ADMIN'));
ALTER TABLE app_user
    ADD COLUMN calendar_token     UUID        NOT NULL DEFAULT gen_random_uuid() UNIQUE,   -- CAL-03 private iCal feed
    ADD COLUMN preferred_language VARCHAR(5)  NOT NULL DEFAULT 'en' CHECK (preferred_language IN ('en', 'es')),
    ADD COLUMN sso_subject        VARCHAR(255) UNIQUE,                                     -- SEC-03 OIDC "sub"
    ADD COLUMN failed_logins      INT         NOT NULL DEFAULT 0,                          -- SEC-02 lockout
    ADD COLUMN locked_until       TIMESTAMPTZ;

CREATE TABLE password_reset_token (                                                -- SEC-01
    token_hash VARCHAR(64) PRIMARY KEY,                                            -- SHA-256 of the emailed token
    user_id    BIGINT      NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    expires_at TIMESTAMPTZ NOT NULL,
    used_at    TIMESTAMPTZ
);

-- ---------------------------------------------------------------- advising
ALTER TABLE student ADD COLUMN advisor_id BIGINT REFERENCES app_user (id);         -- ADV-01
CREATE INDEX ix_student_advisor ON student (advisor_id);

CREATE TABLE advising_note (                                                       -- ADV-02
    id                 BIGSERIAL PRIMARY KEY,
    student_id         BIGINT      NOT NULL REFERENCES student (id) ON DELETE CASCADE,
    author_id          BIGINT      NOT NULL REFERENCES app_user (id),
    body               TEXT        NOT NULL,
    visible_to_student BOOLEAN     NOT NULL DEFAULT FALSE,
    created_at         TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_advising_note_student ON advising_note (student_id, created_at DESC);

-- ---------------------------------------------------------------- degree audit & planning
CREATE TABLE program_requirement (                                                 -- AUD-01
    id          BIGSERIAL PRIMARY KEY,
    program_id  BIGINT       NOT NULL REFERENCES academic_program (id) ON DELETE CASCADE,
    name        VARCHAR(100) NOT NULL,
    description VARCHAR(255),
    sort_order  INT          NOT NULL DEFAULT 0,
    min_courses INT          CHECK (min_courses > 0),                              -- "choose N of these"
    min_units   INT          CHECK (min_units > 0),
    min_grade   VARCHAR(2)   NOT NULL DEFAULT 'D' REFERENCES grade_scale (letter),
    CONSTRAINT ck_requirement_has_rule CHECK (min_courses IS NOT NULL OR min_units IS NOT NULL),
    CONSTRAINT uq_requirement_name UNIQUE (program_id, name)
);
CREATE TABLE program_requirement_course (
    requirement_id BIGINT NOT NULL REFERENCES program_requirement (id) ON DELETE CASCADE,
    course_id      BIGINT NOT NULL REFERENCES course (id),
    PRIMARY KEY (requirement_id, course_id)
);

CREATE TABLE academic_plan (                                                       -- PLN-03 advisor approval
    student_id  BIGINT      PRIMARY KEY REFERENCES student (id) ON DELETE CASCADE,
    status      VARCHAR(10) NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT', 'SUBMITTED', 'APPROVED', 'RETURNED')),
    reviewed_by BIGINT      REFERENCES app_user (id),
    reviewed_at TIMESTAMPTZ,
    comment     TEXT,
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE academic_plan_item (                                                  -- PLN-01
    id         BIGSERIAL PRIMARY KEY,
    student_id BIGINT      NOT NULL REFERENCES student (id) ON DELETE CASCADE,
    term_id    BIGINT      NOT NULL REFERENCES term (id),
    course_id  BIGINT      NOT NULL REFERENCES course (id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_plan_course UNIQUE (student_id, course_id)                       -- PLN-02 plan a course once
);

-- ---------------------------------------------------------------- holds, appointments, overrides
CREATE TABLE student_hold (                                                        -- HLD-01
    id                BIGSERIAL PRIMARY KEY,
    student_id        BIGINT       NOT NULL REFERENCES student (id) ON DELETE CASCADE,
    hold_type         VARCHAR(12)  NOT NULL CHECK (hold_type IN ('FINANCIAL', 'ADVISING', 'DOCUMENTS', 'CONDUCT', 'REGISTRAR')),
    reason            VARCHAR(255) NOT NULL,
    blocks_enrollment BOOLEAN      NOT NULL DEFAULT TRUE,
    placed_by         BIGINT       REFERENCES app_user (id),
    placed_at         TIMESTAMPTZ  NOT NULL DEFAULT now(),
    released_by       BIGINT       REFERENCES app_user (id),
    released_at       TIMESTAMPTZ
);
CREATE INDEX ix_hold_active ON student_hold (student_id) WHERE released_at IS NULL;
-- at most one active automatic financial hold per student (HLD-03)
CREATE UNIQUE INDEX ux_hold_financial_active ON student_hold (student_id) WHERE released_at IS NULL AND hold_type = 'FINANCIAL';

CREATE TABLE enrollment_appointment (                                              -- APT-01
    id               BIGSERIAL PRIMARY KEY,
    term_id          BIGINT      NOT NULL REFERENCES term (id) ON DELETE CASCADE,
    min_units_earned INT         NOT NULL CHECK (min_units_earned >= 0),
    opens_at         TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_appointment UNIQUE (term_id, min_units_earned)
);

CREATE TABLE enrollment_override (                                                 -- OVR-01
    id            BIGSERIAL PRIMARY KEY,
    student_id    BIGINT       NOT NULL REFERENCES student (id) ON DELETE CASCADE,
    section_id    BIGINT       NOT NULL REFERENCES class_section (id) ON DELETE CASCADE,
    override_type VARCHAR(12)  NOT NULL CHECK (override_type IN ('CAPACITY', 'PREREQUISITE')),
    reason        VARCHAR(500) NOT NULL,
    status        VARCHAR(10)  NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'APPROVED', 'DENIED', 'USED', 'CANCELLED')),
    requested_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    decided_by    BIGINT       REFERENCES app_user (id),
    decided_at    TIMESTAMPTZ,
    decision_note VARCHAR(500),
    expires_on    DATE
);
-- one live request per student, section and type (OVR-03)
CREATE UNIQUE INDEX ux_override_live ON enrollment_override (student_id, section_id, override_type) WHERE status IN ('PENDING', 'APPROVED');
CREATE INDEX ix_override_section ON enrollment_override (section_id, status);

-- ---------------------------------------------------------------- gradebook, grade changes, attendance
CREATE TABLE grade_category (                                                      -- GBK-01
    id         BIGSERIAL PRIMARY KEY,
    section_id BIGINT       NOT NULL REFERENCES class_section (id) ON DELETE CASCADE,
    name       VARCHAR(60)  NOT NULL,
    weight     NUMERIC(5,2) NOT NULL CHECK (weight > 0 AND weight <= 100),
    CONSTRAINT uq_category UNIQUE (section_id, name)
);
ALTER TABLE assignment ADD COLUMN category_id BIGINT REFERENCES grade_category (id) ON DELETE SET NULL;

CREATE TABLE grade_change_request (                                                -- GCR-01
    id            BIGSERIAL PRIMARY KEY,
    enrollment_id BIGINT       NOT NULL REFERENCES enrollment (id) ON DELETE CASCADE,
    requested_by  BIGINT       NOT NULL REFERENCES app_user (id),
    old_grade     VARCHAR(2)   NOT NULL REFERENCES grade_scale (letter),
    new_grade     VARCHAR(2)   NOT NULL REFERENCES grade_scale (letter),
    reason        VARCHAR(500) NOT NULL,
    status        VARCHAR(10)  NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'APPROVED', 'DENIED')),
    decided_by    BIGINT       REFERENCES app_user (id),
    decided_at    TIMESTAMPTZ,
    decision_note VARCHAR(500),
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_grade_change_differs CHECK (old_grade <> new_grade)
);
CREATE UNIQUE INDEX ux_grade_change_pending ON grade_change_request (enrollment_id) WHERE status = 'PENDING';

CREATE TABLE attendance_session (                                                  -- ATT-01
    id           BIGSERIAL PRIMARY KEY,
    section_id   BIGINT NOT NULL REFERENCES class_section (id) ON DELETE CASCADE,
    session_date DATE   NOT NULL,
    CONSTRAINT uq_attendance_session UNIQUE (section_id, session_date)
);
CREATE TABLE attendance_record (
    session_id BIGINT     NOT NULL REFERENCES attendance_session (id) ON DELETE CASCADE,
    student_id BIGINT     NOT NULL REFERENCES student (id) ON DELETE CASCADE,
    status     VARCHAR(8) NOT NULL CHECK (status IN ('PRESENT', 'LATE', 'ABSENT', 'EXCUSED')),
    PRIMARY KEY (session_id, student_id)
);

CREATE TABLE announcement (                                                        -- ANN-01
    id         BIGSERIAL PRIMARY KEY,
    section_id BIGINT       NOT NULL REFERENCES class_section (id) ON DELETE CASCADE,
    author_id  BIGINT       NOT NULL REFERENCES app_user (id),
    title      VARCHAR(150) NOT NULL,
    body       TEXT         NOT NULL,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX ix_announcement_section ON announcement (section_id, created_at DESC);

-- ---------------------------------------------------------------- course evaluations (anonymous)
-- EVL-02: who submitted and what they answered live in separate tables with no link between them.
CREATE TABLE evaluation_submission (
    section_id   BIGINT      NOT NULL REFERENCES class_section (id) ON DELETE CASCADE,
    student_id   BIGINT      NOT NULL REFERENCES student (id) ON DELETE CASCADE,
    submitted_on DATE        NOT NULL DEFAULT current_date,
    PRIMARY KEY (section_id, student_id)                                           -- EVL-01 once per class
);
CREATE TABLE evaluation_response (
    id                BIGSERIAL PRIMARY KEY,
    section_id        BIGINT   NOT NULL REFERENCES class_section (id) ON DELETE CASCADE,
    rating_course     SMALLINT NOT NULL CHECK (rating_course BETWEEN 1 AND 5),
    rating_instructor SMALLINT NOT NULL CHECK (rating_instructor BETWEEN 1 AND 5),
    rating_workload   SMALLINT NOT NULL CHECK (rating_workload BETWEEN 1 AND 5),
    comment           TEXT
);

-- ---------------------------------------------------------------- tuition & fees (records only, no payments)
CREATE TABLE tuition_rate (                                                        -- FIN-01
    id           BIGSERIAL PRIMARY KEY,
    term_id      BIGINT        NOT NULL REFERENCES term (id) ON DELETE CASCADE,
    degree_level VARCHAR(20)   NOT NULL CHECK (degree_level IN ('UNDERGRADUATE', 'GRADUATE', 'CERTIFICATE')),
    per_unit     NUMERIC(10,2) NOT NULL CHECK (per_unit >= 0),
    flat_fee     NUMERIC(10,2) NOT NULL DEFAULT 0 CHECK (flat_fee >= 0),
    due_date     DATE          NOT NULL,
    CONSTRAINT uq_tuition_rate UNIQUE (term_id, degree_level)
);
CREATE TABLE account_entry (                                                       -- FIN-02 ledger
    id          BIGSERIAL PRIMARY KEY,
    student_id  BIGINT        NOT NULL REFERENCES student (id) ON DELETE CASCADE,
    term_id     BIGINT        REFERENCES term (id),
    kind        VARCHAR(10)   NOT NULL CHECK (kind IN ('TUITION', 'FEE', 'PAYMENT', 'ADJUSTMENT')),
    description VARCHAR(200)  NOT NULL,
    amount      NUMERIC(10,2) NOT NULL,                                            -- charges positive, payments negative
    due_date    DATE,
    created_by  BIGINT        REFERENCES app_user (id),
    created_at  TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT ck_entry_sign CHECK ((kind = 'PAYMENT' AND amount < 0) OR (kind IN ('TUITION', 'FEE') AND amount >= 0) OR kind = 'ADJUSTMENT')
);
CREATE INDEX ix_account_student ON account_entry (student_id, created_at);
-- FIN-03: one tuition line per student and term, re-assessed in place when units change
CREATE UNIQUE INDEX ux_account_tuition ON account_entry (student_id, term_id) WHERE kind = 'TUITION';

-- ---------------------------------------------------------------- notifications
-- a reminder whose in-app delivery is switched off is kept (hidden) so its dedupe key still stops repeats
ALTER TABLE notification ADD COLUMN hidden BOOLEAN NOT NULL DEFAULT FALSE;

CREATE TABLE notification_preference (                                             -- NTF-04
    user_id BIGINT      NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    type    VARCHAR(30) NOT NULL,
    in_app  BOOLEAN     NOT NULL DEFAULT TRUE,
    email   BOOLEAN     NOT NULL DEFAULT FALSE,
    PRIMARY KEY (user_id, type)
);

-- ---------------------------------------------------------------- documents & files
CREATE TABLE document_verification (                                               -- DOC-02
    code       VARCHAR(12) PRIMARY KEY,
    student_id BIGINT      NOT NULL REFERENCES student (id) ON DELETE CASCADE,
    kind       VARCHAR(12) NOT NULL CHECK (kind IN ('TRANSCRIPT', 'ENROLLMENT')),
    issued_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    summary    TEXT        NOT NULL
);
-- FIL-01: files may live in external storage; data stays NULL and storage_key points at the object.
ALTER TABLE course_material ADD COLUMN storage_key VARCHAR(255);
ALTER TABLE submission      ADD COLUMN storage_key VARCHAR(255);

-- ---------------------------------------------------------------- settings for the new rules
INSERT INTO system_setting (setting_key, setting_value, value_type, description) VALUES
 ('FINANCIAL_HOLD_THRESHOLD', '500.00', 'DECIMAL', 'Past-due balance above which an automatic financial hold is placed (HLD-03)'),
 ('ATTENDANCE_RISK_PERCENT',  '75',     'INT', 'Attendance below this percentage flags a student as at risk (ATT-02)'),
 ('OVERRIDE_VALID_DAYS',      '7',      'INT', 'Days an approved enrollment override stays valid (OVR-04)'),
 ('LOGIN_MAX_ATTEMPTS',       '5',      'INT', 'Failed sign-ins before the account is locked for 15 minutes (SEC-02)');

-- ---------------------------------------------------------------- views
-- AUD-02: courses that count toward requirements (completed with a passing grade, or in progress)
CREATE VIEW v_course_progress AS
SELECT e.student_id, c.id AS course_id, c.code, c.units, e.status, e.grade, t.code AS term_code,
       CASE WHEN e.status = 'COMPLETED' THEN 'DONE' ELSE 'IN_PROGRESS' END AS progress
FROM enrollment e
JOIN class_section s ON s.id = e.section_id
JOIN course c ON c.id = s.course_id
JOIN term t ON t.id = s.term_id
WHERE e.status IN ('COMPLETED', 'ENROLLED');

-- FIN-04: balance and past-due amount per student
CREATE VIEW v_account_balance AS
SELECT s.id AS student_id,
       COALESCE(sum(a.amount), 0)                                                            AS balance,
       GREATEST(COALESCE(sum(a.amount) FILTER (WHERE a.due_date < current_date OR a.kind IN ('PAYMENT', 'ADJUSTMENT')), 0), 0) AS past_due
FROM student s LEFT JOIN account_entry a ON a.student_id = s.id
GROUP BY s.id;

-- ATT-02: attendance rate per student and section
CREATE VIEW v_attendance_rate AS
SELECT sess.section_id, r.student_id,
       count(*)                                                          AS sessions,
       count(*) FILTER (WHERE r.status IN ('PRESENT', 'LATE', 'EXCUSED')) AS attended,
       round(100.0 * count(*) FILTER (WHERE r.status IN ('PRESENT', 'LATE', 'EXCUSED')) / count(*), 1) AS rate
FROM attendance_record r JOIN attendance_session sess ON sess.id = r.session_id
GROUP BY sess.section_id, r.student_id;

-- ---------------------------------------------------------------- audit log (AUD-LOG-01)
CREATE TABLE audit_log (
    id         BIGSERIAL PRIMARY KEY,
    table_name VARCHAR(40) NOT NULL,
    row_id     TEXT        NOT NULL,
    action     VARCHAR(6)  NOT NULL CHECK (action IN ('INSERT', 'UPDATE', 'DELETE')),
    changes    JSONB       NOT NULL,                     -- {"column": [old, new]} for updates, the row for insert/delete
    student_id BIGINT,                                    -- the student the row belongs to, for per-student history
    changed_by BIGINT,                                    -- app user id, from the campuscore.user_id session setting
    changed_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_audit_table_row ON audit_log (table_name, row_id);
CREATE INDEX ix_audit_student ON audit_log (student_id, changed_at DESC);
CREATE INDEX ix_audit_changed_at ON audit_log (changed_at DESC);

-- The application sets campuscore.user_id on each pooled connection it hands out, so the trigger
-- knows who made the change even though every query uses the same database role.
CREATE FUNCTION audit_row() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    old_row JSONB := CASE WHEN TG_OP <> 'INSERT' THEN to_jsonb(OLD) - 'data' - 'password_hash' END;
    new_row JSONB := CASE WHEN TG_OP <> 'DELETE' THEN to_jsonb(NEW) - 'data' - 'password_hash' END;
    diff    JSONB := '{}';
    k       TEXT;
    actor   TEXT  := nullif(current_setting('campuscore.user_id', true), '');
BEGIN
    IF TG_OP = 'UPDATE' THEN
        FOR k IN SELECT jsonb_object_keys(new_row) LOOP
            IF k NOT IN ('updated_at') AND old_row -> k IS DISTINCT FROM new_row -> k THEN
                diff := diff || jsonb_build_object(k, jsonb_build_array(old_row -> k, new_row -> k));
            END IF;
        END LOOP;
        IF diff = '{}' THEN RETURN NEW; END IF;
    ELSE
        diff := COALESCE(new_row, old_row);
    END IF;
    INSERT INTO audit_log (table_name, row_id, action, changes, student_id, changed_by)
    VALUES (TG_TABLE_NAME,
            COALESCE(new_row ->> 'id', old_row ->> 'id', COALESCE(new_row, old_row) ->> 'setting_key'),
            TG_OP, diff,
            CASE WHEN TG_TABLE_NAME = 'student' THEN (COALESCE(new_row, old_row) ->> 'id')::BIGINT
                 ELSE (COALESCE(new_row, old_row) ->> 'student_id')::BIGINT END,
            actor::BIGINT);
    RETURN COALESCE(NEW, OLD);
END $$;

CREATE TRIGGER audit_student          AFTER INSERT OR UPDATE OR DELETE ON student              FOR EACH ROW EXECUTE FUNCTION audit_row();
CREATE TRIGGER audit_enrollment       AFTER INSERT OR UPDATE OR DELETE ON enrollment           FOR EACH ROW EXECUTE FUNCTION audit_row();
CREATE TRIGGER audit_submission_score AFTER UPDATE OF score, feedback ON submission            FOR EACH ROW EXECUTE FUNCTION audit_row();
CREATE TRIGGER audit_setting          AFTER UPDATE ON system_setting                           FOR EACH ROW EXECUTE FUNCTION audit_row();
CREATE TRIGGER audit_hold             AFTER INSERT OR UPDATE OR DELETE ON student_hold         FOR EACH ROW EXECUTE FUNCTION audit_row();
CREATE TRIGGER audit_override         AFTER INSERT OR UPDATE OR DELETE ON enrollment_override  FOR EACH ROW EXECUTE FUNCTION audit_row();
CREATE TRIGGER audit_grade_change     AFTER INSERT OR UPDATE ON grade_change_request           FOR EACH ROW EXECUTE FUNCTION audit_row();
CREATE TRIGGER audit_account          AFTER INSERT OR UPDATE OR DELETE ON account_entry        FOR EACH ROW EXECUTE FUNCTION audit_row();
CREATE TRIGGER audit_section          AFTER INSERT OR UPDATE OR DELETE ON class_section        FOR EACH ROW EXECUTE FUNCTION audit_row();
CREATE TRIGGER audit_app_user         AFTER UPDATE OF role, email, locked_until ON app_user    FOR EACH ROW EXECUTE FUNCTION audit_row();
