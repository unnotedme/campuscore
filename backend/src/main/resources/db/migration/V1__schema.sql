-- CampusCore core schema. Invariants are enforced here (FKs, CHECKs, partial unique
-- indexes) as well as in the service layer, so bad data cannot enter through any path.

-- ---------------------------------------------------------------- security / users
CREATE TABLE app_user (
    id            BIGSERIAL PRIMARY KEY,
    email         VARCHAR(255) NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    full_name     VARCHAR(150) NOT NULL,
    role          VARCHAR(20)  NOT NULL CHECK (role IN ('STUDENT', 'PROFESSOR', 'ADMIN')),
    department    VARCHAR(100),
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX ux_app_user_email ON app_user (lower(email));            -- REG-02

-- ---------------------------------------------------------------- configuration
CREATE TABLE system_setting (                                                   -- CFG-01
    setting_key   VARCHAR(60) PRIMARY KEY,
    setting_value VARCHAR(255) NOT NULL,
    value_type    VARCHAR(10)  NOT NULL CHECK (value_type IN ('INT', 'DECIMAL', 'BOOLEAN', 'STRING')),
    description   VARCHAR(255),
    updated_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE grade_scale (                                                      -- GRD-01
    letter        VARCHAR(2) PRIMARY KEY,
    points        NUMERIC(3, 2) NOT NULL CHECK (points BETWEEN 0 AND 4),
    counts_in_gpa BOOLEAN NOT NULL,
    passing       BOOLEAN NOT NULL,
    sort_order    INT NOT NULL
);

-- ---------------------------------------------------------------- catalogue
CREATE TABLE academic_program (                                                 -- CAT-01
    id             BIGSERIAL PRIMARY KEY,
    code           VARCHAR(20)  NOT NULL UNIQUE,
    name           VARCHAR(150) NOT NULL,
    degree_level   VARCHAR(20)  NOT NULL CHECK (degree_level IN ('UNDERGRADUATE', 'GRADUATE', 'CERTIFICATE')),
    required_units INT          NOT NULL CHECK (required_units > 0),
    active         BOOLEAN      NOT NULL DEFAULT TRUE
);

CREATE TABLE course (                                                           -- CAT-02
    id          BIGSERIAL PRIMARY KEY,
    code        VARCHAR(20)  NOT NULL UNIQUE,
    title       VARCHAR(150) NOT NULL,
    description TEXT,
    department  VARCHAR(100) NOT NULL,
    units       INT          NOT NULL CHECK (units BETWEEN 1 AND 6),
    active      BOOLEAN      NOT NULL DEFAULT TRUE
);

CREATE TABLE course_prerequisite (                                              -- CAT-03
    id              BIGSERIAL PRIMARY KEY,
    course_id       BIGINT     NOT NULL REFERENCES course (id) ON DELETE CASCADE,
    prerequisite_id BIGINT     NOT NULL REFERENCES course (id),
    min_grade       VARCHAR(2) NOT NULL DEFAULT 'D' REFERENCES grade_scale (letter),
    CONSTRAINT uq_prereq UNIQUE (course_id, prerequisite_id),
    CONSTRAINT ck_prereq_not_self CHECK (course_id <> prerequisite_id)
);

CREATE TABLE program_course (
    program_id       BIGINT      NOT NULL REFERENCES academic_program (id) ON DELETE CASCADE,
    course_id        BIGINT      NOT NULL REFERENCES course (id),
    requirement_type VARCHAR(10) NOT NULL CHECK (requirement_type IN ('CORE', 'ELECTIVE')),
    PRIMARY KEY (program_id, course_id)
);

CREATE TABLE term (                                                             -- CAT-04
    id               BIGSERIAL PRIMARY KEY,
    code             VARCHAR(10)  NOT NULL UNIQUE,
    name             VARCHAR(60)  NOT NULL,
    start_date       DATE NOT NULL,
    end_date         DATE NOT NULL,
    enrollment_open  DATE NOT NULL,
    enrollment_close DATE NOT NULL,
    drop_deadline    DATE NOT NULL,
    CONSTRAINT ck_term_dates CHECK (start_date < end_date
        AND enrollment_open <= enrollment_close
        AND drop_deadline BETWEEN start_date AND end_date)
);

CREATE TABLE class_section (                                                    -- CAT-05
    id                BIGSERIAL PRIMARY KEY,
    course_id         BIGINT      NOT NULL REFERENCES course (id),
    term_id           BIGINT      NOT NULL REFERENCES term (id),
    section_code      VARCHAR(10) NOT NULL,
    instructor_id     BIGINT      REFERENCES app_user (id),
    meeting_days      VARCHAR(7),                          -- e.g. 'MWF', 'TR' (R = Thursday)
    start_time        TIME,
    end_time          TIME,
    room              VARCHAR(40),
    capacity          INT         NOT NULL CHECK (capacity > 0),
    waitlist_capacity INT         NOT NULL DEFAULT 0 CHECK (waitlist_capacity >= 0),
    status            VARCHAR(10) NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'CLOSED', 'CANCELLED')),
    CONSTRAINT uq_section UNIQUE (course_id, term_id, section_code),
    CONSTRAINT ck_section_time CHECK (start_time IS NULL OR end_time > start_time),
    CONSTRAINT ck_section_days CHECK (meeting_days IS NULL OR meeting_days ~ '^[MTWRFSU]+$')
);
CREATE INDEX ix_section_term ON class_section (term_id);
CREATE INDEX ix_section_instructor ON class_section (instructor_id);

-- ---------------------------------------------------------------- students
CREATE TABLE student (
    id             BIGSERIAL PRIMARY KEY,
    user_id        BIGINT      NOT NULL UNIQUE REFERENCES app_user (id),
    student_number VARCHAR(10) NOT NULL UNIQUE,                                 -- REG-03
    date_of_birth  DATE,
    phone          VARCHAR(30),
    address        VARCHAR(255),
    program_id     BIGINT      REFERENCES academic_program (id),
    status         VARCHAR(12) NOT NULL DEFAULT 'APPLICANT' CHECK (status IN
                   ('APPLICANT', 'ACTIVE', 'ON_LEAVE', 'PROBATION', 'SUSPENDED', 'WITHDRAWN', 'GRADUATED')),
    admitted_on    DATE,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at     TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE SEQUENCE student_number_seq START 1000001;
CREATE INDEX ix_student_status ON student (status);
CREATE INDEX ix_student_program ON student (program_id);

CREATE TABLE student_status_history (                                           -- STS-03
    id          BIGSERIAL PRIMARY KEY,
    student_id  BIGINT      NOT NULL REFERENCES student (id) ON DELETE CASCADE,
    from_status VARCHAR(12),
    to_status   VARCHAR(12) NOT NULL,
    reason      VARCHAR(255),
    changed_by  BIGINT      REFERENCES app_user (id),
    changed_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_status_history_student ON student_status_history (student_id, changed_at DESC);

-- ---------------------------------------------------------------- enrollment & grades
CREATE TABLE enrollment (
    id                BIGSERIAL PRIMARY KEY,
    student_id        BIGINT      NOT NULL REFERENCES student (id),
    section_id        BIGINT      NOT NULL REFERENCES class_section (id),
    status            VARCHAR(12) NOT NULL CHECK (status IN ('ENROLLED', 'WAITLISTED', 'DROPPED', 'COMPLETED')),
    waitlist_position INT,
    grade             VARCHAR(2)  REFERENCES grade_scale (letter),
    grade_posted_at   TIMESTAMPTZ,
    enrolled_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_waitlist_position CHECK ((status = 'WAITLISTED') = (waitlist_position IS NOT NULL)),
    CONSTRAINT ck_completed_has_grade CHECK (status <> 'COMPLETED' OR grade IS NOT NULL)
);
-- A student holds at most one live seat per section (history rows may repeat).
CREATE UNIQUE INDEX ux_enrollment_active ON enrollment (student_id, section_id)
    WHERE status IN ('ENROLLED', 'WAITLISTED');
CREATE INDEX ix_enrollment_section_status ON enrollment (section_id, status);
CREATE INDEX ix_enrollment_student ON enrollment (student_id);

-- ---------------------------------------------------------------- coursework
CREATE TABLE course_material (                                                  -- CWK-01
    id           BIGSERIAL PRIMARY KEY,
    section_id   BIGINT       NOT NULL REFERENCES class_section (id) ON DELETE CASCADE,
    title        VARCHAR(150) NOT NULL,
    description  TEXT,
    file_name    VARCHAR(255),
    content_type VARCHAR(100),
    size_bytes   BIGINT,
    data         BYTEA,
    uploaded_by  BIGINT       NOT NULL REFERENCES app_user (id),
    uploaded_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE assignment (                                                       -- CWK-02
    id          BIGSERIAL PRIMARY KEY,
    section_id  BIGINT        NOT NULL REFERENCES class_section (id) ON DELETE CASCADE,
    title       VARCHAR(150)  NOT NULL,
    description TEXT,
    type        VARCHAR(10)   NOT NULL CHECK (type IN ('HOMEWORK', 'QUIZ', 'TEST', 'EXAM', 'PROJECT')),
    due_at      TIMESTAMPTZ   NOT NULL,
    max_points  NUMERIC(6, 2) NOT NULL CHECK (max_points > 0),
    created_by  BIGINT        NOT NULL REFERENCES app_user (id),
    created_at  TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX ix_assignment_section_due ON assignment (section_id, due_at);

CREATE TABLE submission (                                                       -- CWK-03/04
    id            BIGSERIAL PRIMARY KEY,
    assignment_id BIGINT      NOT NULL REFERENCES assignment (id) ON DELETE CASCADE,
    student_id    BIGINT      NOT NULL REFERENCES student (id),
    content       TEXT,
    file_name     VARCHAR(255),
    content_type  VARCHAR(100),
    data          BYTEA,
    submitted_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    late          BOOLEAN     NOT NULL DEFAULT FALSE,
    score         NUMERIC(6, 2) CHECK (score >= 0),
    feedback      TEXT,
    graded_at     TIMESTAMPTZ,
    CONSTRAINT uq_submission UNIQUE (assignment_id, student_id)
);

-- ---------------------------------------------------------------- messaging
CREATE TABLE conversation (                                                     -- MSG-01
    id         BIGSERIAL PRIMARY KEY,
    subject    VARCHAR(150) NOT NULL,
    section_id BIGINT       REFERENCES class_section (id) ON DELETE SET NULL,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE conversation_participant (                                         -- MSG-02
    conversation_id BIGINT NOT NULL REFERENCES conversation (id) ON DELETE CASCADE,
    user_id         BIGINT NOT NULL REFERENCES app_user (id),
    last_read_at    TIMESTAMPTZ,
    PRIMARY KEY (conversation_id, user_id)
);

CREATE TABLE message (
    id              BIGSERIAL PRIMARY KEY,
    conversation_id BIGINT      NOT NULL REFERENCES conversation (id) ON DELETE CASCADE,
    sender_id       BIGINT      NOT NULL REFERENCES app_user (id),
    body            TEXT        NOT NULL CHECK (length(body) > 0),
    sent_at         TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_message_conversation ON message (conversation_id, sent_at);

-- ---------------------------------------------------------------- calendar & notifications
CREATE TABLE calendar_event (                                                   -- CAL-01 (personal events)
    id          BIGSERIAL PRIMARY KEY,
    owner_id    BIGINT       NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    title       VARCHAR(150) NOT NULL,
    description TEXT,
    starts_at   TIMESTAMPTZ  NOT NULL,
    ends_at     TIMESTAMPTZ,
    CONSTRAINT ck_event_range CHECK (ends_at IS NULL OR ends_at >= starts_at)
);
CREATE INDEX ix_event_owner ON calendar_event (owner_id, starts_at);

CREATE TABLE notification (                                                     -- NTF-01
    id         BIGSERIAL PRIMARY KEY,
    user_id    BIGINT       NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    type       VARCHAR(30)  NOT NULL,
    title      VARCHAR(150) NOT NULL,
    body       TEXT,
    link       VARCHAR(255),
    dedupe_key VARCHAR(120) UNIQUE,                                              -- NTF-02 idempotency
    read_at    TIMESTAMPTZ,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX ix_notification_user ON notification (user_id, created_at DESC);

-- ---------------------------------------------------------------- AI assistant history
CREATE TABLE ai_chat_message (
    id         BIGSERIAL PRIMARY KEY,
    user_id    BIGINT      NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    role       VARCHAR(10) NOT NULL CHECK (role IN ('user', 'assistant')),
    content    TEXT        NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_ai_chat_user ON ai_chat_message (user_id, created_at);
