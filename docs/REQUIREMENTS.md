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
- **PRF-01** Every user can add a profile picture (PNG, JPEG or WebP, at most 2 MB). The server checks the file's real type from its first bytes, not the type the browser sends.
- **PRF-02** Uploading again replaces the picture; it shows in the top bar, the menu and the account page.
- **PRF-03** Removing the picture brings back the initials.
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
  `MAX_UNITS_PER_TERM`, `PROBATION_MAX_UNITS`, `PROBATION_GPA_THRESHOLD`, `GRADUATION_MIN_GPA`, `REMINDER_HOURS_BEFORE`, `WAITLIST_AUTO_PROMOTE`,
  `FINANCIAL_HOLD_THRESHOLD`, `ATTENDANCE_RISK_PERCENT`, `OVERRIDE_VALID_DAYS`, `LOGIN_MAX_ATTEMPTS`.

### 2.12 Advising & degree progress (ADV / AUD / PLN)
- **ADV-01** An advisor sees their caseload (students assigned to them), with plans waiting for review first; the registrar sees all advised students and assigns advisors.
- **ADV-02** Advisors write notes on a student's record; a note is private unless shared, and a shared note notifies the student.
- **AUD-01** A program has requirement groups; each group needs a number of courses *or* a number of units from a list.
- **AUD-02** A course counts toward a group only with a passing grade at or above the group's minimum grade; `W`, `I` and `F` never count.
- **AUD-03** The audit shows each group as complete, in progress, planned or not yet met, and the student is eligible to graduate when every group is complete, the program's units are earned and the GPA meets `GRADUATION_MIN_GPA`.
- **PLN-01** Students plan courses into future terms only.
- **PLN-02** A course appears in a plan once, and not if it is already passed or being taken.
- **PLN-03** A plan is submitted to the advisor, who approves it or returns it with a comment; any later change returns it to draft.
- **PLN-04** A planned course whose prerequisite is not passed, in progress or planned in an earlier term is flagged.
- **PLN-05** A planned term over `MAX_UNITS_PER_TERM` is flagged.

### 2.13 Holds, appointments & permissions (HLD / APT / OVR)
- **HLD-01** Holds have a type (financial, advising, documents, conduct, registrar), a reason the student can see, and may block enrollment.
- **HLD-02** Only the registrar places or releases non-advising holds; an advisor may place and release advising holds for their own advisees.
- **HLD-03** A past-due balance above `FINANCIAL_HOLD_THRESHOLD` places a financial hold automatically; paying it down releases it.
- **ENR-12** A student with a blocking hold cannot enroll.
- **APT-01** Each term may have enrollment appointments by units earned; a student may enroll from the time of the highest band they reach.
- **APT-02** More units earned never means a later appointment.
- **ENR-13** A student cannot enroll before their appointment time.
- **OVR-01** Students may ask for a seat in a full class or a prerequisite waiver, with a reason of at least 10 characters; one open request per class and type.
- **OVR-02** An approved capacity override skips the seat check (ENR-09); a prerequisite override skips ENR-06.
- **OVR-03** The class's instructor (or the registrar) decides; approval lasts `OVERRIDE_VALID_DAYS` days.
- **OVR-04** An approval is used once, by the enrollment it allowed.

### 2.14 Teaching tools (GBK / GCR / ATT / ANN / EVL)
- **GBK-01** Instructors define weighted grade categories per class; weights total at most 100%.
- **GBK-02** The running score is the weighted average of category percentages; categories with no graded work are left out and the rest re-scaled; uncategorised work gets the leftover weight; missing work after its due date counts as zero.
- **GBK-03** A suggested letter uses fixed cut-offs (A ≥ 93, A- ≥ 90 … D ≥ 60); the instructor still posts the final grade.
- **GCR-01** After a term ends, a non-registrar cannot change a final grade directly; they request a change with a reason.
- **GCR-02** The registrar approves or denies; approval changes the grade and re-checks academic standing.
- **GCR-03** One pending request per enrollment.
- **ATT-01** Attendance is taken per class date, never for a future date; saving the same date replaces it.
- **ATT-02** A student under `ATTENDANCE_RISK_PERCENT` attendance is flagged and appears in the at-risk report.
- **ANN-01** Class announcements notify every enrolled student.
- **EVL-01** Each enrolled student may evaluate a class once, from 21 days before the term ends until 60 days after.
- **EVL-02** Responses are stored without the student's identity.
- **EVL-03** Results are shown only when at least 3 students have answered.

### 2.15 Finance, records & operations (FIN / DOC / ROL / AUD-LOG)
- **FIN-01** Tuition rates are per term and degree level: an amount per unit plus a flat fee, with a due date.
- **FIN-02** The ledger records tuition, fees, payments and adjustments; balance and past-due amount are derived in SQL.
- **FIN-03** Tuition is recalculated whenever a student's enrolled units change.
- **FIN-04** The registrar sees balances and records payments.
- **DOC-01** Students download an official transcript and an enrollment letter as PDF.
- **DOC-02** Each PDF carries a verification code that anyone can check on a public page.
- **ROL-01** The registrar copies a term's sections (optionally instructors, appointment bands and grade categories) into another term, with a preview first.
- **ROL-02** Rollover skips sections that already exist, so running it twice changes nothing.
- **AUD-LOG-01** Changes to sensitive tables (students, enrollments, scores, holds, overrides, grade changes, ledger, settings, users) are logged by database triggers, so changes made outside the app are logged too.
- **AUD-LOG-02** Each entry records the signed-in user who made it; password hashes and file contents are never logged.

### 2.16 Self-service, notifications & integration (SEC / NTF / CAL / SCH / SSO / I18N / LIVE / AI)
- **SEC-01** Users can reset a forgotten password with an e-mailed one-time link that expires after an hour; the reply never reveals whether an address exists.
- **SEC-02** `LOGIN_MAX_ATTEMPTS` wrong passwords lock the account for 15 minutes.
- **SSO-01** Optional OpenID Connect sign-in matches users by e-mail the first time, then by the provider's own identifier. An e-mail the provider marks as unverified is never matched.
- **NTF-04** Users choose, per notification type, whether to get it in the app and by e-mail.
- **NTF-05** E-mail goes out over SMTP when configured, after the change is committed.
- **CAL-03** Each user has a private iCal feed URL that can be regenerated to revoke the old one.
- **SCH-01** The schedule builder combines sections of the chosen courses without time clashes, optionally around the student's current classes.
- **SCH-02** Options are ranked by fewer days on campus, then fewer gaps, then no waitlists.
- **I18N-01** The interface is available in English and Spanish. Each user chooses it in Account settings (not on the sign-in page); the choice is saved on the account. Before sign-in, the browser's last choice or its own language is used.
- **LIVE-01** New notifications and messages are pushed to open browser tabs.
- **AI-04** The assistant can use tools: catalogue search, timetable building and the degree audit.
- **AI-05** The assistant may offer action buttons (enroll, add to plan); the action runs only when the user presses it, through the normal API and its rules.
- **AI-06** Answers stream as they are written.
- **AI-07** Instructors can ask for draft feedback on a submission; it is never saved or sent without their edit.
- **FIL-01** Uploaded files are stored in the database, on disk or in S3-compatible storage, chosen by configuration. Replacing or removing a file also removes the stored copy.

## 3. Non-functional requirements
- **NFR-01 Security** — stateless JWT authentication; role-based authorization (`STUDENT`, `PROFESSOR`, `ADVISOR`, `ADMIN`); passwords stored with BCrypt; users only see their own records unless they are staff.
- **NFR-02 Data integrity** — relational constraints (FKs, CHECKs, partial unique indexes) enforce invariants in the database, not only in code.
- **NFR-03 Schema versioning** — all schema changes are Flyway migrations.
- **NFR-04 Testability** — business rules are unit-tested with a fixed `Clock`; API flows are integration-tested against PostgreSQL.
- **NFR-05 API** — RESTful JSON, consistent error body `{code, message, violations[]}`; HTTP 422 for business-rule violations.
