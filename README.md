# CampusCore — Student Information System

A simplified Student Information System inspired by PeopleSoft Campus Solutions: registration,
programs and course catalogue, enrollment with waitlists and business-rule validation, grades and
transcripts, student status lifecycle, coursework (documents, homework, tests), student ↔ professor
chat, calendar and notifications, administrative reporting, and an AI assistant powered by Claude.

| Layer | Technology |
|---|---|
| API | Java 21, Spring Boot 3.5 (Web, Data JPA, Security / OAuth2 resource server with JWT, Validation) |
| Database | PostgreSQL, schema versioned with Flyway |
| Frontend | React 19 + TypeScript, Vite, React Router |
| AI | Anthropic Java SDK (`claude-opus-5-5`) |
| Tests | JUnit 5, Mockito, AssertJ, Spring MockMvc against PostgreSQL |

## What it demonstrates

- **Requirements gathering** — [`docs/REQUIREMENTS.md`](docs/REQUIREMENTS.md) lists every functional rule with an ID
  (`ENR-06`, `STS-04`, …). The same IDs appear in code comments, API error responses and test names.
- **Relational design & SQL** — [`docs/DATA_MODEL.md`](docs/DATA_MODEL.md); constraints in the DB (partial unique
  index for "one live seat per section", CHECKs for waitlist/grade invariants), reporting views, window functions,
  `FILTER` aggregates, `SELECT … FOR UPDATE` to stop overbooking, `ON CONFLICT DO NOTHING` for idempotent reminders.
- **Business rules** — enrollment validation (status, window, duplicates, prerequisites with minimum grade, time
  conflicts, unit caps, probation caps), FIFO waitlists with re-validated auto-promotion, late-drop `W` grades,
  a status state machine, automatic probation from GPA, graduation checks.
- **System configuration** — rule parameters live in `system_setting` and are editable in the admin UI.
- **Testing** — 62 unit tests (pure rule engine with a fixed clock, Mockito service tests) + 15 API integration tests.

## Running locally

Prerequisites: JDK 21+, Maven, Node 20+, PostgreSQL running locally.

```bash
createdb campuscore
```

```bash
cd backend && mvn spring-boot:run
```

```bash
cd frontend && npm install && npm run dev
```

Open http://localhost:5173. Flyway creates the schema and loads demo data on first start
(the `prod` profile skips demo data). Database settings: `DB_URL`, `DB_USER`, `DB_PASSWORD`.

### Demo accounts (password `password123`)

| Account | Who | Try this |
|---|---|---|
| `ana@campuscore.edu` | Student, good standing | Enrollment → **Check** MATH201 (time conflict) or CS301 (missing prerequisite); submit the Linked list lab |
| `david@campuscore.edu` | Student, #1 on the CS201 waitlist | Gets promoted when Chloe (`chloe@…`) drops CS201 |
| `emma@campuscore.edu` | Student on probation | Reduced unit cap; shows up in the at-risk report |
| `farid@campuscore.edu` | Applicant | Cannot enroll until the registrar admits them |
| `mchen@campuscore.edu` | Professor (CS) | Grade Big-O submissions, publish assignments, post final grades |
| `admin@campuscore.edu` | Registrar | Students & status changes, sections, reports + CSV, settings |

Demo dates are relative to the day the database was created, so there is always an open
enrollment window and upcoming deadlines.

### AI assistant

The assistant sends Claude a snapshot of the signed-in user's own data (classes, deadlines,
submission state, grades, or for professors what needs grading) and answers planning questions.
It is read-only by design. Credentials are read from the environment by the Anthropic SDK:

```bash
export ANTHROPIC_API_KEY=...
```

Without credentials, or with `CAMPUSCORE_AI_ENABLED=false`, the endpoint returns a rule-based
summary instead of failing (requirement AI-03). Model: `CAMPUSCORE_AI_MODEL` (default `claude-opus-5-5`).
Requests use server-side refusal fallbacks (`fallbacks: "default"`, beta `server-side-fallback-2026-07-01`)
and low effort, which suits short chat replies.

## Tests

```bash
cd backend && mvn verify
```

`mvn test` runs the unit tests only. `mvn verify` also runs `*IT` integration tests, which need a
`campuscore_test` database (`createdb campuscore_test`); it is cleaned and re-migrated on every run.

## Project layout

```
backend/
  src/main/java/com/campuscore/
    auth/          JWT login, registration, users
    student/       profiles, status state machine, status history
    catalog/       programs, courses, prerequisites, terms, sections
    enrollment/    EnrollmentValidator (rules ENR-01…08), waitlists, drops
    grades/        grade scale, grade posting, transcript, GPA
    coursework/    materials, assignments/tests, submissions, scoring
    messaging/     conversations between students and professors
    calendar/      merged calendar (classes, deadlines, term dates, personal events)
    notification/  notifications + scheduled deadline reminders
    reporting/     SQL reports + CSV export
    settings/      configurable business-rule parameters
    ai/            context builder, Claude gateway, offline fallback
  src/main/resources/db/migration   schema + reference data + views
  src/main/resources/db/demo        demo data
frontend/src/pages                   one file per screen; admin/ for registrar screens
docs/                                requirements and data model
```

## API overview

| Area | Endpoints |
|---|---|
| Auth | `POST /api/auth/login`, `POST /api/auth/register`, `GET /api/auth/me` |
| Catalogue (public) | `GET /api/catalog/programs`, `/courses`, `/terms`, `/terms/{id}/sections` |
| Enrollment | `GET/POST /api/enrollments`, `POST /api/enrollments/validate`, `DELETE /api/enrollments/{id}` |
| Grades | `POST /api/grades`, `GET /api/grades/transcript` |
| Coursework | `/api/sections/{id}/materials`, `/api/sections/{id}/assignments`, `/api/assignments/{id}/submissions`, `/api/submissions/{id}/score` |
| Messaging | `/api/conversations`, `/api/conversations/{id}/messages` |
| Calendar | `GET /api/calendar?from&to`, `POST /api/calendar/events` |
| Notifications | `GET /api/notifications`, `POST /api/notifications/read-all` |
| AI | `POST /api/ai/chat`, `GET /api/ai/history` |
| Admin | `/api/students`, `/api/students/{id}/status`, `/api/admin/{programs,courses,terms,sections}`, `/api/reports/{id}[/csv]`, `/api/settings` |

Business-rule violations return HTTP 422 with every violated rule:

```json
{ "code": "ENROLLMENT_REJECTED", "message": "Cannot enroll in MATH101-01",
  "violations": [ { "rule": "ENR-05", "message": "MATH101 has already been completed" },
                  { "rule": "ENR-07", "message": "Time conflict with STAT200-01 (F 09:00–12:00)" } ] }
```

## Possible next steps

- WebSockets for chat and notifications (currently short-interval polling)
- Object storage for files (currently `BYTEA`)
- Degree audit against `program_course` requirements
- Testcontainers so integration tests don't need a local PostgreSQL
