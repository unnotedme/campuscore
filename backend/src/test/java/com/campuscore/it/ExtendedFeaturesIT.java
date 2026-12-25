package com.campuscore.it;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

/**
 * API tests for degree audit, planning, holds, overrides, advising, gradebook, grade changes, attendance,
 * announcements, evaluations, the tuition ledger, the audit log, account security, calendar feeds,
 * documents, the schedule builder and the offline AI tools. Each test is rolled back.
 *
 * Extra demo cast (V101): Dr. Linda Wong (user 11) advises students 1–5; Farid has a documents hold,
 * Emma an advising hold and a past-due balance; Ben's prerequisite request for CS301-01 is pending.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(FreshDatabaseConfig.class)
@Transactional
class ExtendedFeaturesIT {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcClient jdbc;
    @Autowired com.campuscore.auth.AuthService auth;
    @Autowired jakarta.persistence.EntityManager em;

    private String token(String email) throws Exception {
        String body = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"password123\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return json.readTree(body).get("token").asText();
    }

    private ResultActions as(String who, MockHttpServletRequestBuilder req) throws Exception {
        return mvc.perform(req.header("Authorization", "Bearer " + token(who + "@campuscore.edu")).contentType(MediaType.APPLICATION_JSON));
    }

    private JsonNode body(ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString());
    }

    private long enrollmentId(long studentId, long sectionId) {
        return jdbc.sql("SELECT id FROM enrollment WHERE student_id = ? AND section_id = ? ORDER BY id DESC LIMIT 1")
                .params(studentId, sectionId).query(Long.class).single();
    }

    // ------------------------------------------------------------------ degree audit & plan

    @Test
    @DisplayName("AUD-01/02: requirement groups count completed, in-progress and planned courses")
    void degreeAudit() throws Exception {
        as("ana", get("/api/degree/me/audit")).andExpect(status().isOk())
                .andExpect(jsonPath("$.programCode").value("BSCS"))
                .andExpect(jsonPath("$.eligibleToGraduate").value(false))
                .andExpect(jsonPath("$.requirements[0].name").value("Computer science core"))
                .andExpect(jsonPath("$.requirements[0].outcome").value("PLANNED"))          // CS101 done, CS201 now, CS301/310 planned
                .andExpect(jsonPath("$.requirements[1].outcome").value("COMPLETE"))         // MATH101 B+
                .andExpect(jsonPath("$.requirements[2].outcome").value("IN_PROGRESS"));     // STAT200 this term
    }

    @Test
    @DisplayName("AUD-02: a grade below the requirement's minimum does not count")
    void gradeBelowMinimum() throws Exception {
        // Emma: CS101 'D' but the CS core needs C or better
        JsonNode audit = body(as("lwong", get("/api/degree/students/5/audit")).andExpect(status().isOk()));
        JsonNode cs101 = audit.get("requirements").get(0).get("courses").get(0);
        assertThat(cs101.get("code").asText()).isEqualTo("CS101");
        assertThat(cs101.get("progress").asText()).isEqualTo("MISSING");
        assertThat(cs101.get("note").asText()).contains("below the required C");
    }

    @Test
    @DisplayName("PLN-02/03: duplicates rejected; advisor approves; a later change returns the plan to draft")
    void planWorkflow() throws Exception {
        as("ana", post("/api/degree/students/1/plan/items").content("{\"termId\":3,\"courseId\":1}"))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("PLN-02"));
        as("ben", get("/api/degree/students/1/plan")).andExpect(status().isForbidden());

        as("lwong", post("/api/degree/students/1/plan/review").content("{\"approve\":true,\"comment\":\"Looks good\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.reviewedBy").value("Dr. Linda Wong"));
        as("ana", get("/api/notifications")).andExpect(jsonPath("$[0].title").value("Your plan was approved"));

        as("ana", post("/api/degree/students/1/plan/items").content("{\"termId\":3,\"courseId\":7}"))
                .andExpect(status().isUnprocessableEntity());   // STAT200 is being taken now (PLN-02)
        as("ana", post("/api/degree/students/1/plan/items").content("{\"termId\":3,\"courseId\":8}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("DRAFT"));
    }

    @Test
    @DisplayName("PLN-04: a planned course whose prerequisite is not planned earlier gets a warning")
    void planPrerequisiteWarning() throws Exception {
        // Ben plans BUS510 (needs STAT200, which he is taking now) – fine; MATH201 needs MATH101 (done) – fine;
        // CS310 needs CS201, which he is taking now – fine. Emma plans CS301, which needs CS201 she has not taken.
        as("lwong", post("/api/degree/students/5/plan/items").content("{\"termId\":3,\"courseId\":3}")).andExpect(status().isOk())
                .andExpect(jsonPath("$.warnings[0].rule").value("PLN-04"))
                .andExpect(jsonPath("$.warnings[0].message", containsString("Needs CS201")));
    }

    // ------------------------------------------------------------------ holds, overrides, appointments

    @Test
    @DisplayName("ENR-12/HLD-02: a blocking hold stops enrollment until the registrar releases it")
    void holdsBlockEnrollment() throws Exception {
        as("emma", post("/api/enrollments/validate").content("{\"sectionId\":5}"))
                .andExpect(jsonPath("$.violations[*].rule", hasItem("ENR-12")));
        long holdId = body(as("admin", get("/api/students/5/holds"))).get(0).get("id").asLong();

        as("mchen", post("/api/holds/" + holdId + "/release")).andExpect(status().isForbidden());
        as("lwong", post("/api/holds/" + holdId + "/release")).andExpect(status().isOk())   // advising hold, her advisee
                .andExpect(jsonPath("$.releasedBy").value("Dr. Linda Wong"));
        as("emma", post("/api/enrollments/validate").content("{\"sectionId\":5}"))
                .andExpect(jsonPath("$.violations[*].rule", not(hasItem("ENR-12"))));
        as("lwong", post("/api/students/5/holds").content("{\"holdType\":\"FINANCIAL\",\"reason\":\"x\",\"blocksEnrollment\":true}"))
                .andExpect(status().isForbidden());                                             // only the registrar
    }

    @Test
    @DisplayName("OVR-01/04: the instructor approves a prerequisite waiver and the student can enroll once")
    void prerequisiteOverride() throws Exception {
        as("ben", post("/api/enrollments/validate").content("{\"sectionId\":7}"))
                .andExpect(jsonPath("$.outcome").value("REJECT"))
                .andExpect(jsonPath("$.violations[*].rule", hasItem("ENR-06")));
        long id = body(as("mchen", get("/api/overrides?pending=true"))).findValues("id").stream()
                .map(JsonNode::asLong).filter(x -> jdbc.sql("SELECT section_id FROM enrollment_override WHERE id = ?").param(x)
                        .query(Long.class).single() == 7L).findFirst().orElseThrow();
        as("rortiz", post("/api/overrides/" + id + "/decision").content("{\"approve\":true}")).andExpect(status().isForbidden());
        as("mchen", post("/api/overrides/" + id + "/decision").content("{\"approve\":true,\"note\":\"Summer course accepted\"}"))
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.expiresOn").value(LocalDate.now().plusDays(7).toString()));

        as("ben", post("/api/enrollments").content("{\"sectionId\":7}")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("ENROLLED"));
        assertThat(jdbc.sql("SELECT status FROM enrollment_override WHERE id = ?").param(id).query(String.class).single()).isEqualTo("USED");
        as("ben", post("/api/overrides").content("{\"sectionId\":7,\"overrideType\":\"PREREQUISITE\",\"reason\":\"short\"}"))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("OVR-01"));
    }

    @Test
    @DisplayName("OVR-02: an approved capacity override lets a student into a full class")
    void capacityOverride() throws Exception {
        long id = jdbc.sql("SELECT id FROM enrollment_override WHERE student_id = 4 AND section_id = 4").query(Long.class).single();
        as("mchen", post("/api/overrides/" + id + "/decision").content("{\"approve\":true}")).andExpect(status().isOk());
        as("david", post("/api/enrollments/validate").content("{\"sectionId\":4}"))
                .andExpect(jsonPath("$.violations[*].rule", not(hasItem("ENR-09"))));
    }

    @Test
    @DisplayName("ENR-13/APT-02: appointments must not let fewer units register earlier; a future time blocks")
    void appointments() throws Exception {
        String future = java.time.Instant.now().plusSeconds(86400 * 3).toString();
        as("admin", post("/api/admin/appointments").content("{\"termId\":2,\"minUnitsEarned\":30,\"opensAt\":\"" + future + "\"}"))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("APT-02"));
        jdbc.sql("UPDATE enrollment_appointment SET opens_at = now() + interval '3 days' WHERE term_id = 2").update();
        as("ana", post("/api/enrollments/validate").content("{\"sectionId\":5}"))
                .andExpect(jsonPath("$.violations[*].rule", hasItem("ENR-13")));
        as("ana", get("/api/appointments/me")).andExpect(jsonPath("$[0].open").value(false));
    }

    // ------------------------------------------------------------------ advising

    @Test
    @DisplayName("ADV-01/02: advisors see their caseload; private notes stay private")
    void advising() throws Exception {
        as("lwong", get("/api/advising/advisees")).andExpect(jsonPath("$", hasSize(5)))
                .andExpect(jsonPath("$[0].planStatus").value("SUBMITTED"));
        as("emma", get("/api/advising/me/notes")).andExpect(jsonPath("$", hasSize(1)));
        as("lwong", get("/api/advising/students/5/notes")).andExpect(jsonPath("$", hasSize(2)));
        as("lwong", get("/api/advising/students/6/notes")).andExpect(status().isForbidden());   // not her advisee
        as("lwong", post("/api/advising/students/1/notes").content("{\"body\":\"Consider a minor in math\",\"visibleToStudent\":true}"))
                .andExpect(status().isOk());
        as("ana", get("/api/notifications")).andExpect(jsonPath("$[0].type").value("ADVISING"));
        as("ana", get("/api/conversations/contacts")).andExpect(jsonPath("$[*].role", hasItem("ADVISOR")));
    }

    // ------------------------------------------------------------------ teaching

    @Test
    @DisplayName("GBK-01/02: weights over 100% are refused; the gradebook suggests a letter")
    void gradebook() throws Exception {
        as("mchen", put("/api/sections/4/categories").content("[{\"name\":\"Homework\",\"weight\":60},{\"name\":\"Exams\",\"weight\":60}]"))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("GBK-01"));
        as("ana", get("/api/sections/4/gradebook")).andExpect(status().isForbidden());
        JsonNode gb = body(as("mchen", get("/api/sections/4/gradebook")).andExpect(status().isOk()));
        assertThat(gb.get("categories")).hasSize(2);
        assertThat(gb.get("rows")).hasSize(3);
        as("ana", get("/api/sections/4/my-grade")).andExpect(status().isOk()).andExpect(jsonPath("$.categories", hasSize(2)));
    }

    @Test
    @DisplayName("GCR-01/03: after the term, grades change only through a request the registrar approves")
    void gradeChange() throws Exception {
        long benMath = enrollmentId(2, 2);   // MATH101 last term, A-
        as("rortiz", post("/api/grades").content("{\"grades\":[{\"enrollmentId\":" + benMath + ",\"grade\":\"A\"}]}"))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("GCR-01"));
        long id = body(as("rortiz", post("/api/grade-changes").content(
                "{\"enrollmentId\":" + benMath + ",\"newGrade\":\"A\",\"reason\":\"Missed a page of the final exam when adding up\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PENDING"))).get("id").asLong();
        as("rortiz", post("/api/grade-changes/" + id + "/decision").content("{\"approve\":true}")).andExpect(status().isForbidden());
        as("admin", post("/api/grade-changes/" + id + "/decision").content("{\"approve\":true}"))
                .andExpect(jsonPath("$.status").value("APPROVED"));
        em.flush();
        assertThat(jdbc.sql("SELECT grade FROM enrollment WHERE id = ?").param(benMath).query(String.class).single()).isEqualTo("A");
    }

    @Test
    @DisplayName("ATT-01/02: attendance is recorded per date and feeds the at-risk report")
    void attendance() throws Exception {
        String today = LocalDate.now().toString();
        as("mchen", put("/api/sections/4/attendance?date=" + LocalDate.now().plusDays(1))
                .content("[{\"studentId\":1,\"status\":\"PRESENT\"}]"))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("ATT-01"));
        as("mchen", put("/api/sections/4/attendance?date=" + today).content(
                "[{\"studentId\":1,\"status\":\"PRESENT\"},{\"studentId\":2,\"status\":\"LATE\"},{\"studentId\":3,\"status\":\"ABSENT\"}]"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.recorded").value(true));
        JsonNode summary = body(as("mchen", get("/api/sections/4/attendance/summary")));
        assertThat(summary.get(0).get("studentName").asText()).isEqualTo("Chloe Kim");
        assertThat(summary.get(0).get("atRisk").asBoolean()).isTrue();
        as("admin", get("/api/reports/at-risk")).andExpect(jsonPath("$.rows[*].student", hasItem("Chloe Kim")));
    }

    @Test
    @DisplayName("ANN-01: an announcement notifies every enrolled student")
    void announcement() throws Exception {
        as("ana", post("/api/sections/4/announcements").content("{\"title\":\"x\",\"body\":\"y\"}")).andExpect(status().isForbidden());
        as("mchen", post("/api/sections/4/announcements").content("{\"title\":\"Room change\",\"body\":\"We meet in ENG-110 on Monday.\"}"))
                .andExpect(status().isOk());
        as("chloe", get("/api/notifications")).andExpect(jsonPath("$[0].type").value("ANNOUNCEMENT"))
                .andExpect(jsonPath("$[0].title").value("CS201-01: Room change"));
        as("ana", get("/api/sections/4/announcements")).andExpect(jsonPath("$[0].title").value("Room change"));
    }

    @Test
    @DisplayName("EVL-01/02/03: one anonymous evaluation per class; results only from 3 responses")
    void evaluations() throws Exception {
        as("rortiz", get("/api/sections/2/evaluation-results")).andExpect(jsonPath("$.visible").value(false));
        as("ben", get("/api/evaluations/pending")).andExpect(jsonPath("$[*].sectionId", hasItem(2)));
        as("ben", post("/api/sections/2/evaluation").content("{\"ratingCourse\":5,\"ratingInstructor\":5,\"ratingWorkload\":3,\"comment\":\"Great\"}"))
                .andExpect(status().isOk());
        as("ben", post("/api/sections/2/evaluation").content("{\"ratingCourse\":1,\"ratingInstructor\":1,\"ratingWorkload\":1}"))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("EVL-01"));
        as("rortiz", get("/api/sections/2/evaluation-results")).andExpect(jsonPath("$.visible").value(true))
                .andExpect(jsonPath("$.responses").value(3));
        // nothing links the response to Ben
        assertThat(jdbc.sql("SELECT count(*) FROM information_schema.columns WHERE table_name = 'evaluation_response' AND column_name = 'student_id'")
                .query(Integer.class).single()).isZero();
    }

    // ------------------------------------------------------------------ finance & audit

    @Test
    @DisplayName("FIN-02/HLD-03: a past-due balance places a financial hold; recording payment releases it")
    void financialHold() throws Exception {
        as("emma", get("/api/account/me")).andExpect(jsonPath("$.pastDue").value(3000.00));
        as("admin", post("/api/admin/finance/sync-holds")).andExpect(jsonPath("$.changed").value(1));
        as("emma", get("/api/holds/me")).andExpect(jsonPath("$[*].holdType", hasItem("FINANCIAL")));
        as("mchen", get("/api/students/5/account")).andExpect(status().isForbidden());
        as("admin", post("/api/students/5/account").content("{\"kind\":\"PAYMENT\",\"description\":\"Bank transfer\",\"amount\":3000}"))
                .andExpect(jsonPath("$.pastDue").value(0));
        as("emma", get("/api/holds/me")).andExpect(jsonPath("$[*].holdType", not(hasItem("FINANCIAL"))));
    }

    @Test
    @DisplayName("FIN-03: tuition follows enrolled units")
    void tuitionReassessed() throws Exception {
        long before = jdbc.sql("SELECT amount FROM account_entry WHERE student_id = 2 AND term_id = 2 AND kind = 'TUITION'")
                .query(java.math.BigDecimal.class).single().longValue();
        long section = jdbc.sql("""
                INSERT INTO class_section (course_id, term_id, section_code, instructor_id, meeting_days, start_time, end_time, room, capacity, waitlist_capacity)
                VALUES (8, 2, '09', 4, 'TR', '15:00', '16:15', 'BUS-101', 20, 5) RETURNING id""").query(Long.class).single();
        as("ben", post("/api/enrollments").content("{\"sectionId\":" + section + "}")).andExpect(status().isCreated());   // BUS500, 3 units
        long after = jdbc.sql("SELECT amount FROM account_entry WHERE student_id = 2 AND term_id = 2 AND kind = 'TUITION'")
                .query(java.math.BigDecimal.class).single().longValue();
        assertThat(after - before).isEqualTo(3 * rate());
    }

    private long rate() {
        return jdbc.sql("SELECT per_unit FROM tuition_rate WHERE term_id = 2 AND degree_level = 'UNDERGRADUATE'")
                .query(java.math.BigDecimal.class).single().longValue();
    }

    @Test
    @DisplayName("AUD-LOG-01/02: changes are logged with the signed-in user")
    void auditLog() throws Exception {
        as("admin", put("/api/settings/MAX_UNITS_PER_TERM").content("{\"value\":\"20\"}")).andExpect(status().isOk());
        em.flush();   // the test transaction never commits, so write pending JPA changes before reading the log
        as("admin", get("/api/admin/audit?table=system_setting")).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].changedBy").value("Registrar Office"))
                .andExpect(jsonPath("$[0].changes", containsString("\"setting_value\": [\"18\", \"20\"]")));
        as("mchen", get("/api/admin/audit")).andExpect(status().isForbidden());
    }

    // ------------------------------------------------------------------ account security

    @Test
    @DisplayName("SEC-01: a reset link sets a new password once")
    void passwordReset() throws Exception {
        mvc.perform(post("/api/auth/forgot-password").contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"nobody@example.edu\"}"))
                .andExpect(status().isAccepted());
        mvc.perform(post("/api/auth/forgot-password").contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"chloe@campuscore.edu\"}"))
                .andExpect(status().isAccepted());
        String mail = body(as("admin", get("/api/notifications/outbox"))).get(0).get("body").asText();
        String resetToken = mail.substring(mail.indexOf("token=") + 6).split("\\s")[0];
        String reset = "{\"token\":\"" + resetToken + "\",\"password\":\"a-new-password\"}";
        mvc.perform(post("/api/auth/reset-password").contentType(MediaType.APPLICATION_JSON).content(reset)).andExpect(status().isOk());
        mvc.perform(post("/api/auth/reset-password").contentType(MediaType.APPLICATION_JSON).content(reset))
                .andExpect(status().isUnprocessableEntity());
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"chloe@campuscore.edu\",\"password\":\"a-new-password\"}")).andExpect(status().isOk());
    }

    @Test
    @DisplayName("SEC-02: five wrong passwords lock the account, even for the right password")
    void lockout() throws Exception {
        String wrong = "{\"email\":\"farid@campuscore.edu\",\"password\":\"wrong-password\"}";
        for (int i = 0; i < 5; i++) {
            mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(wrong)).andExpect(status().isUnauthorized());
        }
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"farid@campuscore.edu\",\"password\":\"password123\"}"))
                .andExpect(status().isLocked()).andExpect(jsonPath("$.code").value("ACCOUNT_LOCKED"));
        // the counter is written in its own transaction; undo it so other tests can use Farid
        jdbc.sql("UPDATE app_user SET failed_logins = 0, locked_until = NULL WHERE email = 'farid@campuscore.edu'").update();
    }

    // ------------------------------------------------------------------ calendar, documents, schedule, AI

    @Test
    @DisplayName("CAL-03: the private iCal feed works without signing in and can be revoked")
    void icalFeed() throws Exception {
        String url = body(as("ana", get("/api/calendar/feed-url"))).get("url").asText();
        String path = url.substring(url.indexOf("/api/"));
        String ics = mvc.perform(get(path)).andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/calendar")).andReturn().getResponse().getContentAsString();
        assertThat(ics).startsWith("BEGIN:VCALENDAR\r\n").contains("BEGIN:VEVENT", "CS201-01", "END:VCALENDAR");
        as("ana", post("/api/calendar/feed-url/regenerate")).andExpect(status().isOk());
        mvc.perform(get(path)).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("DOC-01/02: transcripts are PDFs with a code anyone can verify")
    void documents() throws Exception {
        byte[] pdf = as("ana", get("/api/documents/me/transcript.pdf")).andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF)).andReturn().getResponse().getContentAsByteArray();
        assertThat(new String(pdf, 0, 5)).isEqualTo("%PDF-");
        String code = jdbc.sql("SELECT code FROM document_verification ORDER BY issued_at DESC LIMIT 1").query(String.class).single();
        mvc.perform(get("/api/verify/" + code)).andExpect(status().isOk())
                .andExpect(jsonPath("$.kind").value("TRANSCRIPT")).andExpect(jsonPath("$.studentName").value("Ana Lopez"));
        mvc.perform(get("/api/verify/NOPE-NOPE")).andExpect(status().isNotFound());
        as("ben", get("/api/students/1/transcript.pdf")).andExpect(status().isForbidden());
        as("ana", get("/api/documents/me/enrollment-letter.pdf")).andExpect(status().isOk());
    }

    @Test
    @DisplayName("SCH-01/02: the builder finds clash-free combinations around current classes")
    void scheduleBuilder() throws Exception {
        // David keeps STAT200 (F 9–12); CS301-01 (TR 13:00) and BUS510-01 (TR 18:00) fit around it
        as("david", post("/api/schedule-builder").content("{\"termId\":2,\"courseIds\":[3,9],\"keepCurrent\":true}"))
                .andExpect(jsonPath("$.options", hasSize(1)))
                .andExpect(jsonPath("$.options[0].sections[*].sectionId", containsInAnyOrder(7, 9)));
        // MATH201-01 (MW 9:30) clashes with Ben's CS201-01 (MW 9:00–10:30)
        as("ben", post("/api/schedule-builder").content("{\"termId\":2,\"courseIds\":[6],\"keepCurrent\":true}"))
                .andExpect(jsonPath("$.options", hasSize(0)));
    }

    @Test
    @DisplayName("AI-04: the offline degree answer lists the plannable terms once, on one line")
    void offlineDegreeAnswer() throws Exception {
        String content = body(as("david", post("/api/ai/chat").content("{\"message\":\"How close am I to graduating?\"}"))
                .andExpect(status().isOk())).get("content").asText();
        assertThat(content).contains("Terms you can plan: ").doesNotContain("Plannable term");
        assertThat(content.split("Terms you can plan", -1)).hasSize(2);
    }

    // ------------------------------------------------------------------ single sign-on

    @Test
    @DisplayName("SSO-01/02: sign-on links by verified e-mail once, then by subject; an unverified e-mail never links")
    void ssoLinking() {
        assertThat(auth.ssoLogin("sub-x", "ana@campuscore.edu", false)).isEmpty();
        assertThat(auth.ssoLogin("sub-x", "nobody@campuscore.edu", true)).isEmpty();
        assertThat(auth.ssoLogin("sub-ana", "ANA@campuscore.edu", true).orElseThrow().user().email()).isEqualTo("ana@campuscore.edu");
        assertThat(auth.ssoLogin("sub-ana", "changed@example.edu", true).orElseThrow().user().email()).isEqualTo("ana@campuscore.edu");
        assertThat(auth.ssoLogin("sub-other", "ana@campuscore.edu", true)).isEmpty();              // already linked to sub-ana
        assertThat(auth.ssoLogin("sub-ben", "ben@campuscore.edu", null)).isPresent();              // provider sends no claim
    }

    // ------------------------------------------------------------------ profile pictures

    private static final byte[] PNG = java.util.Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==");

    private ResultActions upload(String who, byte[] data, String declaredType) throws Exception {
        return mvc.perform(multipart(org.springframework.http.HttpMethod.PUT, "/api/auth/me/avatar")
                .file(new org.springframework.mock.web.MockMultipartFile("file", "me.png", declaredType, data))
                .header("Authorization", "Bearer " + token(who + "@campuscore.edu")));
    }

    @Test
    @DisplayName("PRF-01/02/03: upload, view, replace and remove a profile picture")
    void profilePicture() throws Exception {
        long anaUser = jdbc.sql("SELECT id FROM app_user WHERE email = 'ana@campuscore.edu'").query(Long.class).single();
        as("ana", get("/api/auth/me")).andExpect(jsonPath("$.avatarUpdatedAt").doesNotExist());
        upload("ana", PNG, "image/png").andExpect(status().isOk()).andExpect(jsonPath("$.avatarUpdatedAt").exists());
        as("mchen", get("/api/auth/users/" + anaUser + "/avatar")).andExpect(status().isOk())
                .andExpect(content().contentType("image/png")).andExpect(content().bytes(PNG));
        upload("ana", PNG, "image/png").andExpect(status().isOk());                                  // replacing keeps one row
        assertThat(jdbc.sql("SELECT count(*) FROM user_avatar WHERE user_id = ?").param(anaUser).query(Long.class).single()).isEqualTo(1);
        as("ana", delete("/api/auth/me/avatar")).andExpect(status().isOk()).andExpect(jsonPath("$.avatarUpdatedAt").doesNotExist());
        as("ana", get("/api/auth/users/" + anaUser + "/avatar")).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("PRF-01: the picture's real type is checked, not the type the browser claims")
    void profilePictureRejectsNonImages() throws Exception {
        upload("ana", "<svg onload=alert(1)>".getBytes(), "image/png")
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("PRF-01"));
        upload("ana", new byte[0], "image/png").andExpect(status().isUnprocessableEntity());
    }

    @Test
    @DisplayName("AI-03/05: without Claude, a timetable request still uses the tools and offers a confirm button")
    void offlineAssistantTools() throws Exception {
        as("david", post("/api/ai/chat").content("{\"message\":\"Build me a timetable for CS301 and BUS510\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.source").value("offline"))
                .andExpect(jsonPath("$.content", containsString("Option 1")))
                .andExpect(jsonPath("$.suggestions[0].kind").value("ENROLL"))
                .andExpect(jsonPath("$.suggestions[0].sectionIds", containsInAnyOrder(7, 9)));
        as("mchen", post("/api/ai/feedback-draft/" + jdbc.sql("SELECT min(id) FROM submission").query(Long.class).single()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.source").value("template"));
    }

    @Test
    @DisplayName("NTF-04: a type switched off in-app is not shown")
    void notificationPreferences() throws Exception {
        as("chloe", put("/api/notifications/preferences").content("[{\"type\":\"ANNOUNCEMENT\",\"label\":\"\",\"inApp\":false,\"email\":true}]"))
                .andExpect(jsonPath("$[?(@.type == 'ANNOUNCEMENT')].inApp", hasItem(false)));
        as("mchen", post("/api/sections/4/announcements").content("{\"title\":\"Quiet\",\"body\":\"Only by email\"}")).andExpect(status().isOk());
        as("chloe", get("/api/notifications")).andExpect(jsonPath("$[*].title", not(hasItem("CS201-01: Quiet"))));
    }

    @Test
    @DisplayName("ROL-01/02: rollover copies sections once")
    void rollover() throws Exception {
        String req = "{\"fromTermId\":2,\"toTermId\":3,\"copyInstructors\":true,\"copyAppointments\":true,\"copyGradeCategories\":true,\"dryRun\":false}";
        as("admin", post("/api/admin/rollover").content(req)).andExpect(jsonPath("$.sectionsCopied").value(8))
                .andExpect(jsonPath("$.categoriesCopied").value(4));
        as("admin", post("/api/admin/rollover").content(req)).andExpect(jsonPath("$.sectionsCopied").value(0))
                .andExpect(jsonPath("$.sectionsSkipped").value(8));
    }
}
