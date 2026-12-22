# CampusCore — Data Model

The schema lives in `backend/src/main/resources/db/migration` (Flyway). Demo data is a
separate migration location (`db/demo`) so production deployments can leave it out.

```mermaid
erDiagram
    APP_USER ||--o| STUDENT : "is (role STUDENT)"
    APP_USER ||--o{ CLASS_SECTION : "teaches"
    ACADEMIC_PROGRAM ||--o{ STUDENT : "enrolls"
    ACADEMIC_PROGRAM ||--o{ PROGRAM_COURSE : "requires"
    COURSE ||--o{ PROGRAM_COURSE : ""
    COURSE ||--o{ COURSE_PREREQUISITE : "has"
    COURSE ||--o{ CLASS_SECTION : "offered as"
    TERM ||--o{ CLASS_SECTION : "schedules"
    STUDENT ||--o{ ENROLLMENT : ""
    CLASS_SECTION ||--o{ ENROLLMENT : ""
    GRADE_SCALE ||--o{ ENROLLMENT : "grade"
    STUDENT ||--o{ STUDENT_STATUS_HISTORY : ""
    CLASS_SECTION ||--o{ COURSE_MATERIAL : ""
    CLASS_SECTION ||--o{ ASSIGNMENT : ""
    ASSIGNMENT ||--o{ SUBMISSION : ""
    STUDENT ||--o{ SUBMISSION : ""
    CONVERSATION ||--o{ CONVERSATION_PARTICIPANT : ""
    CONVERSATION ||--o{ MESSAGE : ""
    APP_USER ||--o{ NOTIFICATION : ""
    APP_USER ||--o{ CALENDAR_EVENT : "personal"
    APP_USER ||--o{ AI_CHAT_MESSAGE : ""
    APP_USER ||--o| USER_AVATAR : "profile picture"
```

Advising, records and operations (migration `V3`):

```mermaid
erDiagram
    APP_USER ||--o{ STUDENT : "advises (advisor_id)"
    STUDENT ||--o{ ADVISING_NOTE : ""
    ACADEMIC_PROGRAM ||--o{ PROGRAM_REQUIREMENT : "has"
    PROGRAM_REQUIREMENT ||--o{ PROGRAM_REQUIREMENT_COURSE : "lists"
    COURSE ||--o{ PROGRAM_REQUIREMENT_COURSE : ""
    STUDENT ||--o| ACADEMIC_PLAN : ""
    ACADEMIC_PLAN ||--o{ ACADEMIC_PLAN_ITEM : ""
    TERM ||--o{ ACADEMIC_PLAN_ITEM : ""
    STUDENT ||--o{ STUDENT_HOLD : ""
    TERM ||--o{ ENROLLMENT_APPOINTMENT : ""
    STUDENT ||--o{ ENROLLMENT_OVERRIDE : "requests"
    CLASS_SECTION ||--o{ ENROLLMENT_OVERRIDE : ""
    CLASS_SECTION ||--o{ GRADE_CATEGORY : ""
    GRADE_CATEGORY ||--o{ ASSIGNMENT : "weights"
    ENROLLMENT ||--o{ GRADE_CHANGE_REQUEST : ""
    CLASS_SECTION ||--o{ ATTENDANCE_SESSION : ""
    ATTENDANCE_SESSION ||--o{ ATTENDANCE_RECORD : ""
    CLASS_SECTION ||--o{ ANNOUNCEMENT : ""
    CLASS_SECTION ||--o{ EVALUATION_SUBMISSION : "who answered"
    CLASS_SECTION ||--o{ EVALUATION_RESPONSE : "what (anonymous)"
    TERM ||--o{ TUITION_RATE : ""
    STUDENT ||--o{ ACCOUNT_ENTRY : ""
    STUDENT ||--o{ DOCUMENT_VERIFICATION : ""
    APP_USER ||--o{ NOTIFICATION_PREFERENCE : ""
    APP_USER ||--o{ PASSWORD_RESET_TOKEN : ""
```

## Design notes

- `user_avatar` (V4) keeps the profile picture apart from `app_user`, so loading a user never loads the image. Like other uploads, the bytes stay in the row by default and move to the filesystem or S3 (only `storage_key` kept) when `campuscore.storage.type` says so.

| Concern | Decision |
|---|---|
| One live seat per section | Partial unique index `ux_enrollment_active (student_id, section_id) WHERE status IN ('ENROLLED','WAITLISTED')` — history rows (DROPPED, COMPLETED) may repeat, so a student can retake a failed course. |
| Waitlist integrity | `CHECK ((status = 'WAITLISTED') = (waitlist_position IS NOT NULL))`. |
| Completed means graded | `CHECK (status <> 'COMPLETED' OR grade IS NOT NULL)`. |
| Grade scale as data | `grade_scale` holds points / counts-in-GPA / passing flags, so a school can change its scale without code changes. |
| Configurable rules | `system_setting` key/value table, typed by `value_type`. |
| Case-insensitive e-mail | Unique index on `lower(email)`. |
| Term date sanity | `CHECK` that start < end, open ≤ close, drop deadline inside the term. |
| Meeting days | `CHECK (meeting_days ~ '^[MTWRFSU]+$')` (R = Thursday, the registrar convention). |
| Idempotent reminders | `notification.dedupe_key` is `UNIQUE`; the reminder job inserts `reminder:{assignment}:{student}` and conflicts are ignored. |
| Reporting | Views `v_section_enrollment` (seat counts, fill %) and `v_student_gpa` (units attempted/earned, quality points, GPA) keep reporting SQL in one place. |
| Files | Stored as `BYTEA` by default; with filesystem or S3 storage the bytes move out and the row keeps a `storage_key`. |
| Anonymous evaluations | Two tables: `evaluation_submission (section, student)` stops double voting; `evaluation_response` has no student column, so answers cannot be traced back. |
| One live request | Partial unique indexes allow one pending override per student/class/type, one pending grade change per enrollment, one active financial hold per student. |
| Ledger | `account_entry` amounts are signed (CHECK per kind); `v_account_balance` derives balance and past-due amount; one tuition line per student and term (`ux_account_tuition`) makes reassessment an upsert. |
| Attendance rate | `v_attendance_rate` counts present, late and excused as attended; only absences lower the rate. |
| Degree progress | `v_course_progress` gives each student's best attempt per course (done or in progress), which the audit and the AI tools share. |
| Audit log | A PL/pgSQL trigger `audit_row()` writes inserts, deletes and changed columns of updates to `audit_log` (JSONB), skipping password hashes and file bytes. The app tags each connection with `campuscore.user_id` so the trigger knows who made the change. |
| Secrets | Password-reset tokens are stored as SHA-256 hashes; calendar feed tokens are random UUIDs that can be regenerated. |
