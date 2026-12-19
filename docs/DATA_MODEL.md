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
```

## Design notes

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
| Files | Course materials and submission attachments are stored as `BYTEA` for simplicity; a production system would move them to object storage and keep only a key. |
