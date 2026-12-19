package com.campuscore.it;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.campuscore.notification.DeadlineReminderJob;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

/**
 * End-to-end API tests against PostgreSQL with the demo data set. Each test runs in a
 * transaction that is rolled back, so tests are independent.
 *
 * Demo cast: Ana (student 1), Ben (2), Chloe (3) fill CS201-01 (section 4, capacity 3);
 * David (4) is #1 on its waitlist; Emma (5) is on probation; Farid (6) is an applicant.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(FreshDatabaseConfig.class)
@Transactional
class CampusCoreApiIT {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired DeadlineReminderJob reminderJob;

    private String token(String email) throws Exception {
        String body = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"password123\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return json.readTree(body).get("token").asText();
    }

    private ResultActions as(String email, org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder req)
            throws Exception {
        return mvc.perform(req.header("Authorization", "Bearer " + token(email)).contentType(MediaType.APPLICATION_JSON));
    }

    private JsonNode body(ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString());
    }

    private JsonNode seat(String adminOrStudent, Long studentId, String sectionLabel) throws Exception {
        var req = get("/api/enrollments" + (studentId == null ? "" : "?studentId=" + studentId));
        for (JsonNode e : body(as(adminOrStudent, req).andExpect(status().isOk()))) {
            if (e.get("sectionLabel").asText().equals(sectionLabel)) return e;
        }
        return null;
    }

    @Test
    void badCredentialsAre401() throws Exception {
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"ana@campuscore.edu\",\"password\":\"nope\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("BAD_CREDENTIALS"));
    }

    @Test
    @DisplayName("REG-01 + ENR-01: a newly registered applicant cannot enroll yet")
    void registeredApplicantCannotEnroll() throws Exception {
        String body = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content("""
                        {"fullName":"New Person","email":"new.person@example.edu","password":"longpassword","programId":1}"""))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String tok = json.readTree(body).get("token").asText();

        mvc.perform(get("/api/students/me").header("Authorization", "Bearer " + tok))
                .andExpect(jsonPath("$.status").value("APPLICANT"))
                .andExpect(jsonPath("$.studentNumber").value(org.hamcrest.Matchers.matchesPattern("S\\d{7}")));

        mvc.perform(post("/api/enrollments").header("Authorization", "Bearer " + tok)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"sectionId\":5}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.violations[0].rule").value("ENR-01"));

        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content("""
                        {"fullName":"Dup","email":"NEW.PERSON@example.edu","password":"longpassword"}"""))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("REG-02"));
    }

    @Test
    @DisplayName("ENR-06/07: validation preview reports prerequisite and time-conflict problems")
    void validationPreview() throws Exception {
        as("ana@campuscore.edu", post("/api/enrollments/validate").content("{\"sectionId\":7}"))
                .andExpect(jsonPath("$.outcome").value("REJECT"))
                .andExpect(jsonPath("$.violations[0].rule").value("ENR-06"));
        as("ana@campuscore.edu", post("/api/enrollments/validate").content("{\"sectionId\":6}"))
                .andExpect(jsonPath("$.violations[0].rule").value("ENR-07"));
        as("ana@campuscore.edu", post("/api/enrollments/validate").content("{\"sectionId\":11}"))
                .andExpect(jsonPath("$.outcome").value("ENROLL"));
    }

    @Test
    @DisplayName("ENR-09: once a section is full the next student is waitlisted, then rejected when the waitlist is full")
    void fullSectionWaitlists() throws Exception {
        long sectionId = body(as("admin@campuscore.edu", post("/api/admin/sections").content("""
                        {"courseId":8,"termId":2,"sectionCode":"02","instructorId":4,"meetingDays":"TR",
                         "startTime":"07:00","endTime":"08:00","room":"BUS-021","capacity":1,"waitlistCapacity":1}"""))
                .andExpect(status().isCreated())).get("id").asLong();
        String req = "{\"sectionId\":" + sectionId + "}";

        as("ben@campuscore.edu", post("/api/enrollments").content(req))
                .andExpect(jsonPath("$.status").value("ENROLLED"));
        as("chloe@campuscore.edu", post("/api/enrollments").content(req))
                .andExpect(jsonPath("$.status").value("WAITLISTED"))
                .andExpect(jsonPath("$.waitlistPosition").value(1));
        as("ana@campuscore.edu", post("/api/enrollments").content(req))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.violations[0].rule").value("ENR-09"));
    }

    @Test
    @DisplayName("ENR-10/11: dropping frees the seat and the first waitlisted student is promoted")
    void dropPromotesFromWaitlist() throws Exception {
        assertThat(seat("admin@campuscore.edu", 4L, "CS201-01").get("status").asText()).isEqualTo("WAITLISTED");

        long chloeSeat = seat("chloe@campuscore.edu", null, "CS201-01").get("id").asLong();
        as("chloe@campuscore.edu", delete("/api/enrollments/" + chloeSeat))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DROPPED"))
                .andExpect(jsonPath("$.grade").doesNotExist());   // before the drop deadline

        assertThat(seat("admin@campuscore.edu", 4L, "CS201-01").get("status").asText()).isEqualTo("ENROLLED");
        as("david@campuscore.edu", get("/api/notifications"))
                .andExpect(jsonPath("$[0].type").value("PROMOTED"));
    }

    @Test
    void studentsCannotDropOthersSeats() throws Exception {
        long chloeSeat = seat("chloe@campuscore.edu", null, "CS201-01").get("id").asLong();
        as("ana@campuscore.edu", delete("/api/enrollments/" + chloeSeat)).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("GRD-02 + STS-06: posting an F moves a student below the threshold onto probation")
    void gradePostingTriggersProbation() throws Exception {
        long davidStat = seat("admin@campuscore.edu", 4L, "STAT200-01").get("id").asLong();

        // Dr. Chen does not teach STAT200
        as("mchen@campuscore.edu", post("/api/grades").content("{\"grades\":[{\"enrollmentId\":" + davidStat + ",\"grade\":\"A\"}]}"))
                .andExpect(status().isForbidden());

        as("rortiz@campuscore.edu", post("/api/grades").content("{\"grades\":[{\"enrollmentId\":" + davidStat + ",\"grade\":\"F\"}]}"))
                .andExpect(status().isOk());

        as("admin@campuscore.edu", get("/api/students/4"))
                .andExpect(jsonPath("$.status").value("PROBATION"))
                .andExpect(jsonPath("$.gpa").value(1.56));   // (2.3·4 + 2.0·4 + 0·3) / 11
        as("admin@campuscore.edu", get("/api/students/4/status-history"))
                .andExpect(jsonPath("$[0].toStatus").value("PROBATION"))
                .andExpect(jsonPath("$[0].changedBy").value("System"));
    }

    @Test
    @DisplayName("STS-02: illegal transitions are rejected; STS-05: graduation needs the units")
    void statusRules() throws Exception {
        as("admin@campuscore.edu", post("/api/students/6/status").content("{\"status\":\"GRADUATED\",\"reason\":\"x\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("STS-02"));
        as("admin@campuscore.edu", post("/api/students/1/status").content("{\"status\":\"GRADUATED\",\"reason\":\"done\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("STS-05"));
        as("admin@campuscore.edu", post("/api/students/6/status").content("{\"status\":\"ACTIVE\",\"reason\":\"Admitted\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.admittedOn").exists());
    }

    @Test
    @DisplayName("STS-04: withdrawing a student drops their seats and promotes the waitlist")
    void withdrawalReleasesSeats() throws Exception {
        as("admin@campuscore.edu", post("/api/students/1/status").content("{\"status\":\"WITHDRAWN\",\"reason\":\"Personal reasons\"}"))
                .andExpect(status().isOk());
        assertThat(seat("admin@campuscore.edu", 1L, "CS201-01").get("status").asText()).isEqualTo("DROPPED");
        assertThat(seat("admin@campuscore.edu", 1L, "STAT200-01").get("status").asText()).isEqualTo("DROPPED");
        assertThat(seat("admin@campuscore.edu", 4L, "CS201-01").get("status").asText()).isEqualTo("ENROLLED");
    }

    @Test
    @DisplayName("NFR-01: role-based access")
    void roleBasedAccess() throws Exception {
        as("ana@campuscore.edu", get("/api/reports/status-counts")).andExpect(status().isForbidden());
        as("ana@campuscore.edu", get("/api/students")).andExpect(status().isForbidden());
        as("mchen@campuscore.edu", get("/api/settings")).andExpect(status().isForbidden());
        mvc.perform(get("/api/enrollments")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/catalog/courses")).andExpect(status().isOk());   // public catalogue
    }

    @Test
    @DisplayName("RPT-01…05: every report runs and exports to CSV")
    void reports() throws Exception {
        for (JsonNode r : body(as("admin@campuscore.edu", get("/api/reports")))) {
            String id = r.get("id").asText();
            String q = r.get("needsTerm").asBoolean() ? "?termId=2" : "";
            as("admin@campuscore.edu", get("/api/reports/" + id + q)).andExpect(status().isOk());
            as("admin@campuscore.edu", get("/api/reports/" + id + "/csv" + q))
                    .andExpect(status().isOk())
                    .andExpect(header().string("Content-Type", org.hamcrest.Matchers.startsWith("text/csv")));
        }
        as("admin@campuscore.edu", get("/api/reports/at-risk"))
                .andExpect(jsonPath("$.rows[?(@.student == 'Emma Rossi')]").exists());
    }

    @Test
    @DisplayName("CFG-01 + NTF-02: reminders respect the configured window and are sent only once")
    void remindersAreIdempotent() throws Exception {
        as("admin@campuscore.edu", put("/api/settings/REMINDER_HOURS_BEFORE").content("{\"value\":\"abc\"}"))
                .andExpect(status().isUnprocessableEntity());
        as("admin@campuscore.edu", put("/api/settings/REMINDER_HOURS_BEFORE").content("{\"value\":\"72\"}"))
                .andExpect(status().isOk());

        int first = reminderJob.run();
        int second = reminderJob.run();
        assertThat(first).isPositive();
        assertThat(second).isZero();
        as("ana@campuscore.edu", get("/api/notifications"))
                .andExpect(jsonPath("$[?(@.type == 'DEADLINE_REMINDER')]").exists());
    }

    @Test
    @DisplayName("CWK-03/04: submit, score within bounds, student notified")
    void submitAndScore() throws Exception {
        String sub = mvc.perform(multipart("/api/assignments/2/submissions").param("content", "My linked list")
                        .header("Authorization", "Bearer " + token("ana@campuscore.edu")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.late").value(false))
                .andReturn().getResponse().getContentAsString();
        long id = json.readTree(sub).get("id").asLong();

        as("mchen@campuscore.edu", post("/api/submissions/" + id + "/score").content("{\"score\":101}"))
                .andExpect(status().isUnprocessableEntity());
        as("mchen@campuscore.edu", post("/api/submissions/" + id + "/score").content("{\"score\":95,\"feedback\":\"Nice\"}"))
                .andExpect(status().isOk());
        as("ana@campuscore.edu", get("/api/sections/4/assignments"))
                .andExpect(jsonPath("$[?(@.id == 2)].mySubmission.score").value(org.hamcrest.Matchers.hasItem(95)));
        // David is only waitlisted for CS201, so he cannot see its coursework
        as("david@campuscore.edu", get("/api/sections/4/assignments")).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("MSG-01: students can only message instructors they share a class with")
    void messagingRules() throws Exception {
        as("ana@campuscore.edu", post("/api/conversations").content("""
                        {"recipientUserId":2,"subject":"Office hours","body":"Can I come by Monday?"}"""))
                .andExpect(status().isCreated());
        as("ana@campuscore.edu", post("/api/conversations").content("""
                        {"recipientUserId":4,"subject":"Hi","body":"Hello"}"""))
                .andExpect(status().isForbidden());
        as("mchen@campuscore.edu", get("/api/conversations/unread-count"))
                .andExpect(jsonPath("$.count").value(1));
    }

    @Test
    @DisplayName("AI-03: without Claude configured the assistant still answers from the user's data")
    void assistantFallsBackOffline() throws Exception {
        as("ana@campuscore.edu", post("/api/ai/chat").content("{\"message\":\"What is due soon?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.source").value("offline"))
                .andExpect(jsonPath("$.content").value(org.hamcrest.Matchers.containsString("Linked list lab")));
        as("ana@campuscore.edu", get("/api/ai/history")).andExpect(jsonPath("$.length()").value(2));
    }
}
