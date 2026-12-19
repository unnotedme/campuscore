# CampusCore — Requirements Specification

A simplified Student Information System (SIS) inspired by PeopleSoft Campus Solutions.
This document captures the functional requirements, business rules and non-functional
requirements that the implementation and tests are traced against. Rule IDs (e.g. `ENR-04`)
appear in code comments and test names so each rule can be followed from spec to test.

## 1. Actors

| Actor | Description |
|---|---|
| **Student** | Registers, maintains a profile, browses the catalogue, enrolls, submits coursework, chats with professors, uses the AI assistant. |
| **Professor** | Teaches class sections, publishes materials/assignments/tests, grades, posts final grades, chats with students. |
| **Administrator (Registrar)** | Manages programs, courses, terms, sections, student status and system configuration; runs reports. |
| **System** | Scheduled jobs: deadline reminders, waitlist promotion, academic-standing evaluation. |

## 2. Functional requirements

### 2.1 Registration & profiles (REG)
- **REG-01** A prospective student can self-register (name, e-mail, password, date of birth, intended program). The record is created with status `APPLICANT`.
- **REG-02** E-mail addresses are unique across all users.
- **REG-03** Every student receives a system-generated student number (`S` + 7 digits).
- **REG-04** Students may update their own contact details (phone, address); only administrators may change program or status.
- **REG-05** Administrators can search students by name, e-mail, student number, program and status.

### 2.2 Programs & catalogue (CAT)
- **CAT-01** An academic program has a code, name, degree level and the number of units required to graduate.
- **CAT-02** Courses have a unique code, title, description, department and units (1–6).
- **CAT-03** A course may have prerequisites, each with a minimum grade (default `D`).
- **CAT-04** A term has start/end dates, an enrollment window and a drop deadline.
- **CAT-05** A class section is a course offered in a term, with instructor, meeting days/times, room, capacity and waitlist capacity.

### 2.3 Enrollment & waitlists (ENR)
Validation runs both as a *preview* ("validate my cart") and on the actual enrollment request; all violated rules are reported at once.
- **ENR-01** Only students in status `ACTIVE` or `PROBATION` may enroll.
- **ENR-02** The section must be `OPEN`.
- **ENR-03** Enrollment is allowed only inside the term's enrollment window.
- **ENR-04** A student cannot hold two active seats (enrolled or waitlisted) for the same course in the same term.
- **ENR-05** A student cannot re-take a course already completed with a passing grade.
- **ENR-06** All prerequisites must be completed with at least the required minimum grade.
- **ENR-07** The section's meeting time must not overlap another section the student is enrolled in that term.
- **ENR-08** Units enrolled in the term cannot exceed `MAX_UNITS_PER_TERM` (or `PROBATION_MAX_UNITS` for students on probation).
- **ENR-09** If the section is full, the student is placed on the waitlist (FIFO position) while waitlist capacity remains; otherwise the request is rejected.
- **ENR-10** Dropping before the drop deadline removes the enrollment without academic record. Dropping after the deadline records a `W` grade.
- **ENR-11** When a seat is freed, the first waitlisted student who still passes ENR-07/ENR-08 is promoted automatically and notified; students who fail re-validation stay on the waitlist.

### 2.4 Academic records & grades (GRD)
- **GRD-01** Grades use a configurable scale (`A`…`F`, plus `W` and `I`), each with grade points and flags for "counts in GPA" and "passing".
- **GRD-02** Only the section's instructor (or an administrator) can post final grades, and only for enrolled students. Posting a grade marks the enrollment `COMPLETED`.
- **GRD-03** GPA = Σ(points × units) / Σ(units) over grades that count in GPA. Term and cumulative GPA are both reported.
- **GRD-04** Students can view their unofficial transcript grouped by term.

### 2.5 Student status management (STS)
- **STS-01** Statuses: `APPLICANT`, `ACTIVE`, `ON_LEAVE`, `PROBATION`, `SUSPENDED`, `WITHDRAWN`, `GRADUATED`.
- **STS-02** Only these transitions are allowed:

  | From | To |
  |---|---|
  | APPLICANT | ACTIVE, WITHDRAWN |
  | ACTIVE | ON_LEAVE, PROBATION, SUSPENDED, WITHDRAWN, GRADUATED |
  | ON_LEAVE | ACTIVE, WITHDRAWN |
  | PROBATION | ACTIVE, SUSPENDED, WITHDRAWN |
  | SUSPENDED | ACTIVE, WITHDRAWN |
  | WITHDRAWN | ACTIVE (re-admission) |
  | GRADUATED | — (terminal) |
- **STS-03** Every change is recorded in a status history with reason, actor and timestamp.
- **STS-04** Moving to `SUSPENDED`, `WITHDRAWN` or `ON_LEAVE` drops all active enrollments in terms that have not ended.
- **STS-05** Graduation requires units earned ≥ program required units and cumulative GPA ≥ `GRADUATION_MIN_GPA`.
- **STS-06** After grades are posted, academic standing is re-evaluated: `ACTIVE` students below `PROBATION_GPA_THRESHOLD` go to `PROBATION`; `PROBATION` students at or above it return to `ACTIVE`.

### 2.6 Coursework (CWK)
- **CWK-01** Instructors upload documents (course materials) to a section; enrolled students can download them.
- **CWK-02** Instructors create assignments of type `HOMEWORK`, `QUIZ`, `TEST`, `EXAM` or `PROJECT` with a due date and maximum points.
- **CWK-03** Enrolled students submit text and/or a file. Re-submission replaces the previous one until graded. Late submissions are accepted but flagged.
- **CWK-04** Instructors score submissions (0 ≤ score ≤ max points) with feedback; the student is notified.

### 2.7 Messaging (MSG)
- **MSG-01** Students and professors exchange messages in conversations. A student may start a conversation only with an instructor of a section they are enrolled in (or waitlisted for); professors may message any student in their sections.
- **MSG-02** Unread counts are tracked per participant.

### 2.8 Calendar & notifications (CAL / NTF)
- **CAL-01** The calendar merges class assignment/test due dates, term key dates (start, end, drop deadline) and personal events.
- **NTF-01** Users receive in-app notifications for: enrollment confirmed/waitlisted/promoted, new assignment, grade or score posted, new message, status change.
- **NTF-02** A scheduled job reminds students `REMINDER_HOURS_BEFORE` hours before an unsubmitted assignment is due (at most one reminder per assignment per student).

### 2.9 AI assistant (AI)
- **AI-01** Students and professors can chat with an assistant (Claude) that is given *their own* current data: upcoming deadlines, enrollments, grades, ungraded work.
- **AI-02** The assistant never changes data; it advises (planning a week, prioritising work, drafting messages, summarising what needs grading).
- **AI-03** If the AI service is not configured or unavailable, the endpoint still returns a rule-based summary instead of failing.

### 2.10 Reporting (RPT)
- **RPT-01** Section enrollment/fill-rate report per term (capacity, enrolled, waitlisted, fill %).
- **RPT-02** Student count by status and by program.
- **RPT-03** GPA distribution (bands) and students at academic risk.
- **RPT-04** Waitlist demand report (sections with the longest waitlists).
- **RPT-05** Reports exportable as CSV.

### 2.11 System configuration (CFG)
- **CFG-01** Business-rule parameters are stored in the `system_setting` table and editable by administrators without redeployment:
  `MAX_UNITS_PER_TERM`, `PROBATION_MAX_UNITS`, `PROBATION_GPA_THRESHOLD`, `GRADUATION_MIN_GPA`, `REMINDER_HOURS_BEFORE`, `WAITLIST_AUTO_PROMOTE`.

## 3. Non-functional requirements
- **NFR-01 Security** — stateless JWT authentication; role-based authorization (`STUDENT`, `PROFESSOR`, `ADMIN`); passwords stored with BCrypt; users only see their own records unless they are staff.
- **NFR-02 Data integrity** — relational constraints (FKs, CHECKs, partial unique indexes) enforce invariants in the database, not only in code.
- **NFR-03 Schema versioning** — all schema changes are Flyway migrations.
- **NFR-04 Testability** — business rules are unit-tested with a fixed `Clock`; API flows are integration-tested against PostgreSQL.
- **NFR-05 API** — RESTful JSON, consistent error body `{code, message, violations[]}`; HTTP 422 for business-rule violations.
