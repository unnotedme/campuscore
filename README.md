# CampusCore — Student Information System

A simplified Student Information System inspired by PeopleSoft Campus Solutions: registration,
programs and course catalogue, enrollment with waitlists and business-rule validation, grades and
transcripts, student status lifecycle, coursework (documents, homework, tests), student ↔ professor
chat, calendar and notifications, administrative reporting, and an AI assistant powered by Claude.

It also covers advising and records: degree audit and multi-term academic plans with advisor approval,
holds, enrollment appointments, permission (override) requests, weighted gradebooks, attendance,
announcements, anonymous course evaluations, grade-change approval, a tuition ledger with automatic
financial holds, term rollover, a database-level audit log, PDF transcripts with public verification,
a schedule builder, iCal feeds, real-time updates over WebSockets, e-mail, password reset and lockout,
optional single sign-on, file storage on disk or S3, and English/Spanish.

**Project page:** https://unnotedme.github.io/campuscore/

![The student dashboard: GPA, units this term, upcoming deadlines and enrollment alerts, next to the navigation menu](site/img/dashboard.png)

| Layer | Technology |
|---|---|
| API | Java 21, Spring Boot 3.5 (Web, Data JPA, Security / OAuth2 resource server with JWT, Validation) |
| Database | PostgreSQL, schema versioned with Flyway |
| Frontend | React 19 + TypeScript, Vite, React Router |
| AI | Anthropic Java SDK (`claude-opus-5-5`, tool use, streaming) |
| Extras | WebSockets, Spring Mail, OpenPDF, AWS SDK (S3), springdoc OpenAPI, OAuth2/OIDC client |
| Tests | JUnit 5, Mockito, AssertJ, Spring MockMvc against PostgreSQL; Playwright + axe-core end to end |
| Delivery | Dockerfiles, docker-compose (PostgreSQL, Mailpit), GitHub Actions |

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
- **Testing** — 79 unit tests (rule engine, degree audit, gradebook maths, schedule builder, iCal output) + 44 API
  integration tests against PostgreSQL + 52 Playwright end-to-end tests that run axe on every screen for every role.

## User interface

- **Responsive** for phones (< 640 px), tablets (640–1023 px) and desktops. Tables collapse into labelled cards on
  phones; messages switch between list and conversation views.
- **Hamburger navigation** everywhere: on phones and tablets it opens a modal drawer (focus moves in, Escape closes,
  the page behind is inert); on desktop it shows or hides a docked sidebar, and the choice is remembered.
- **Accessibility (WCAG 2.2 AA)**: skip link, landmarks, one `h1` per page with focus moved to it on navigation,
  per-page titles, labelled controls, ARIA tabs with arrow keys, live regions for results and errors, visible focus,
  4.5:1 text contrast, 44 px touch targets, reduced-motion and forced-colours support. Every screen was checked
  with axe-core for every role at phone and desktop sizes with zero violations; the Playwright suite keeps it that way.
- **Real time**: notifications and messages arrive over a WebSocket (`/ws`), with a toast and live badges.
- **Languages**: English and Spanish for navigation, sign-in and common controls. Each user picks one in
  **Account settings**; it is saved on the account and sets `<html lang>`. Page content is English for now.
- **Profile pictures**: every user can upload a picture in **Account settings**. It is cropped to a square in the
  browser and shows in the top bar and the menu; without one, the initials show.

## Screenshots

All screens use the made-up demo data.

| | |
|---|---|
| ![Degree progress with a units progress bar and requirement groups marked complete, in progress or not met](site/img/degree.png) | ![Schedule builder showing the best clash-free timetable on a weekly grid](site/img/schedule-builder.png) |
| **Degree audit and academic plan** | **Schedule builder** |
| ![The AI assistant answering how close the student is to graduating, with an Add CS201 to my plan button](site/img/assistant.png) | ![Enrollment page listing sections with seats, waitlists and Check and Enroll buttons](site/img/enrollment.png) |
| **AI assistant with one-click actions** | **Enrollment with rule checks** |
| ![Professor gradebook with weighted categories, overall scores and suggested letters](site/img/gradebook.png) | ![Advisor view of a student's record with degree, notes and holds tabs](site/img/advising.png) |
| **Weighted gradebook** | **Advising** |
| ![Registrar reports with a bar chart of section fill rates](site/img/reports.png) | ![Account settings with a profile picture, Change and Remove buttons, and the language choice](site/img/account.png) |
| **Reports with charts** | **Account settings: picture and language** |

<p>
  <img src="site/img/phone-menu.png" width="260" alt="Phone layout with the navigation drawer open over the dashboard">
  <img src="site/img/phone-degree.png" width="260" alt="Phone layout of the degree progress page in one column">
</p>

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
API documentation: http://localhost:8080/swagger-ui.html.

### With Docker

```bash
docker compose up --build
```

Open http://localhost:8081. E-mails the app sends (password resets, notifications) appear in Mailpit at
http://localhost:8025. Set `CAMPUSCORE_JWT_SECRET` (and optionally `ANTHROPIC_API_KEY` with
`CAMPUSCORE_AI_ENABLED=true`) in your shell or a `.env` file first. If a port is taken, set `WEB_PORT` or `MAILPIT_PORT`.

Two optional files add local stand-ins for outside services; use either or both:

```bash
docker compose -f docker-compose.yml -f docker-compose.s3.yml -f docker-compose.sso.yml up --build
```

- `docker-compose.s3.yml` keeps uploads in an S3 bucket (SeaweedFS). Files uploaded under another storage setting are
  not moved, so start with fresh volumes.
- `docker-compose.sso.yml` adds "Sign in with your campus account" through Keycloak. Try `ana` or `mchen`, password
  `password123`; `visitor` shows what someone without a CampusCore account sees. It expects the site on port 8081.

### Optional configuration

| Setting | What it does |
|---|---|
| `SPRING_MAIL_HOST`, `SPRING_MAIL_PORT`, … | Send e-mail over SMTP. Without it, e-mails are logged and kept in the registrar's outbox (`GET /api/notifications/outbox`). |
| `CAMPUSCORE_STORAGE` = `db` \| `filesystem` \| `s3` | Where uploaded files go. `filesystem` uses `CAMPUSCORE_STORAGE_ROOT`; `s3` uses `CAMPUSCORE_S3_BUCKET`, `CAMPUSCORE_S3_REGION` and optionally `CAMPUSCORE_S3_ENDPOINT` (MinIO, R2). AWS credentials come from the standard AWS chain. |
| `CAMPUSCORE_SSO_ENABLED=true` + `spring.security.oauth2.client.registration.campus.*` | Adds "Sign in with your campus account" (OpenID Connect). Users are matched by e-mail, unless the provider marks it unverified. Behind HTTPS, also set `…registration.campus.redirect-uri` to `https://<your site>/login/oauth2/code/campus`. The token comes back in the URL fragment. |
| `CAMPUSCORE_APP_URL`, `CAMPUSCORE_API_URL` | Base URLs used in e-mails, the iCal feed link and PDFs. |
| `CAMPUSCORE_INSTITUTION` | Name printed on transcripts and letters. |

### Demo accounts (password `password123`)

| Account | Who | Try this |
|---|---|---|
| `ana@campuscore.edu` | Student, good standing | Enrollment → **Check** MATH201 (time conflict) or CS301 (missing prerequisite); submit the Linked list lab |
| `david@campuscore.edu` | Student, #1 on the CS201 waitlist | Gets promoted when Chloe (`chloe@…`) drops CS201 |
| `emma@campuscore.edu` | Student on probation | Reduced unit cap; shows up in the at-risk report |
| `farid@campuscore.edu` | Applicant | Cannot enroll until the registrar admits them |
| `ben@campuscore.edu` | Student | Has a pending prerequisite request for CS301 |
| `mchen@campuscore.edu` | Professor (CS) | Grade with **AI draft** feedback, gradebook weights, attendance, announcements, approve Ben's request |
| `lwong@campuscore.edu` | Advisor | Review Ana's submitted plan, write notes, release Emma's advising hold |
| `admin@campuscore.edu` | Registrar | Students, finance (Emma is past due), grade changes, appointments, rollover, audit log, reports with charts |

Demo dates are relative to the day the database was created, so there is always an open
enrollment window and upcoming deadlines.

### AI assistant

The assistant sends Claude a snapshot of the signed-in user's own data (classes, deadlines,
submission state, grades, or for professors what needs grading) and answers planning questions.
It can also use tools: search the catalogue, build conflict-free timetables, read the degree audit,
and offer one-click buttons ("Enroll in CS301-01, BUS510-01", "Add MATH201 to Fall 2027"). It never
changes anything itself: the button calls the normal API, so every enrollment rule still applies.
Answers stream in as they are written (Server-Sent Events). Professors can ask for a draft of feedback
on a submission, which they edit before saving. Credentials are read from the environment by the Anthropic SDK:

```bash
export ANTHROPIC_API_KEY=...
```

Without credentials, or with `CAMPUSCORE_AI_ENABLED=false`, the endpoint returns a rule-based
summary instead of failing (requirement AI-03); common requests (timetables, catalogue search, degree
progress) still use the same tools offline. Model: `CAMPUSCORE_AI_MODEL` (default `claude-opus-5-5`).
Requests use server-side refusal fallbacks (`fallbacks: "default"`, beta `server-side-fallback-2026-07-01`)
and low effort, which suits short chat replies.

## Tests

```bash
cd backend && mvn verify
```

`mvn test` runs the unit tests only. `mvn verify` also runs `*IT` integration tests, which need a
`campuscore_test` database (`createdb campuscore_test`); it is cleaned and re-migrated on every run.
With Docker running you can skip the local database and let Testcontainers start one:

```bash
cd backend && TEST_DB_URL=jdbc:tc:postgresql:16-alpine:///campuscore_test mvn verify
```

End-to-end and accessibility tests (backend running on :8080 with demo data; Vite starts by itself):

```bash
cd frontend && npx playwright install chromium && npx playwright test
```

`PW_CHANNEL=chrome npx playwright test` uses an installed Chrome instead, and
`E2E_BASE_URL=http://localhost:8081` runs these tests against the Docker stack.

What only Docker has (nginx, the uploads volume, e-mail, S3, single sign-on) has its own tests. They change data and
recreate the backend container, so use a throwaway stack:

```bash
export COMPOSE_FILE=docker-compose.yml:docker-compose.s3.yml:docker-compose.sso.yml
docker compose up --build -d
(cd frontend && npx playwright test -c playwright.docker.config.ts)
docker compose down -v     # deletes this stack's data
```

GitHub Actions ([`.github/workflows/ci.yml`](.github/workflows/ci.yml)) runs all of these suites on every push.

## Project layout

```
backend/
  src/main/java/com/campuscore/
    auth/          JWT login, registration, password reset, lockout, SSO, language, profile pictures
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
    ai/            context builder, Claude gateway (tool loop, streaming), tools, offline fallback
    advising/      advisors, caseloads, advising notes
    degree/        degree audit (pure logic) and academic plans
    restriction/   holds, enrollment appointments, permission overrides
    teaching/      gradebook, grade changes, attendance, announcements, evaluations
    finance/       tuition ledger, rates, automatic financial holds
    registrar/     term rollover
    schedule/      schedule builder (backtracking search)
    documents/     PDF transcripts / letters and public verification
    storage/       file storage: database, filesystem or S3
    live/          WebSocket hub for real-time events
    audit/         audit log API; the log itself is written by database triggers
  src/main/resources/db/migration   schema + reference data + views
  src/main/resources/db/demo        demo data
frontend/src/pages                   one file per screen; admin/ for registrar screens
frontend/e2e                         Playwright end-to-end and axe tests
site/                                static project page published to GitHub Pages
docs/                                requirements and data model
```

## API overview

| Area | Endpoints |
|---|---|
| Auth | `POST /api/auth/login`, `/register`, `/forgot-password`, `/reset-password`, `GET /api/auth/me`, `PUT /api/auth/me/language`, `PUT`/`DELETE /api/auth/me/avatar`, `GET /api/auth/users/{id}/avatar`, `GET /api/auth/sso` |
| Catalogue (public) | `GET /api/catalog/programs`, `/courses`, `/terms`, `/terms/{id}/sections` |
| Enrollment | `GET/POST /api/enrollments`, `POST /api/enrollments/validate`, `DELETE /api/enrollments/{id}` |
| Grades | `POST /api/grades`, `GET /api/grades/transcript` |
| Coursework | `/api/sections/{id}/materials`, `/api/sections/{id}/assignments`, `/api/assignments/{id}/submissions`, `/api/submissions/{id}/score` |
| Messaging | `/api/conversations`, `/api/conversations/{id}/messages` |
| Calendar | `GET /api/calendar?from&to`, `POST /api/calendar/events` |
| Notifications | `GET /api/notifications`, `POST /api/notifications/read-all` |
| AI | `POST /api/ai/chat`, `POST /api/ai/chat/stream` (SSE), `POST /api/ai/feedback-draft/{submissionId}`, `GET /api/ai/history` |
| Degree & plan | `GET /api/degree/me/audit`, `/me/plan`, `POST /me/plan/submit`, `/api/degree/students/{id}/plan/items`, `/plan/review` |
| Advising | `/api/advising/advisees`, `/advisors`, `/students/{id}/notes`, `/students/{id}/advisor`, `/me/notes` |
| Holds & permissions | `/api/holds/me`, `/api/students/{id}/holds`, `/api/holds/{id}/release`, `/api/overrides[/me]`, `/api/overrides/{id}/decision`, `/api/appointments/me` |
| Teaching | `/api/sections/{id}/categories`, `/gradebook`, `/my-grade`, `/attendance`, `/announcements`, `/evaluation[-results]`, `/api/grade-changes` |
| Finance | `/api/account/me`, `/api/students/{id}/account`, `/api/admin/finance/{balances,rates,assess/{term},sync-holds}` |
| Documents | `/api/documents/me/{transcript,enrollment-letter}.pdf`, `/api/students/{id}/…pdf`, public `GET /api/verify/{code}` |
| Schedule & calendar | `POST /api/schedule-builder`, `GET /api/calendar/feed-url`, public `GET /api/calendar/feed/{token}.ics` |
| Live updates | WebSocket `/ws?token=…` (pushes `notification` and `message` events) |
| Admin | `/api/students`, `/api/students/{id}/status`, `/api/admin/{programs,courses,terms,sections,appointments,rollover,audit}`, `/api/reports/{id}[/csv]`, `/api/settings`, `/api/notifications/outbox` |

Business-rule violations return HTTP 422 with every violated rule:

```json
{ "code": "ENROLLMENT_REJECTED", "message": "Cannot enroll in MATH101-01",
  "violations": [ { "rule": "ENR-05", "message": "MATH101 has already been completed" },
                  { "rule": "ENR-07", "message": "Time conflict with STAT200-01 (F 09:00–12:00)" } ] }
```

## Known limits

- Single sign-on is OpenID Connect only (no SAML), and needs an identity provider to try.
- Real-time updates use an in-app WebSocket; there is no browser push (VAPID) when the tab is closed.
- Spanish covers navigation, sign-in and common controls, not every page's content.
- S3 storage was run against SeaweedFS and single sign-on against Keycloak, both in Docker on one machine. Neither has
  been tried with a cloud account (AWS S3, Entra ID, Okta, …) or behind HTTPS.
- Changing the storage setting does not move files that are already stored.
