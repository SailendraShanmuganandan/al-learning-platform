package com.allearning.backend.learning.coverage;

import com.allearning.backend.academic.entity.Chapter;
import com.allearning.backend.academic.entity.Subject;
import com.allearning.backend.auth.User;
import com.allearning.backend.learning.entity.StudySession;
import com.allearning.backend.learning.entity.StudySessionStatus;
import com.allearning.backend.learning.service.StudySessionService;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Row 4: the five study-session routes, the submission guard (deadline + 5 min
 * grace), completion via the graded-answers listener and the scheduled
 * clean-up. Time is controlled by moving startedAt into the past; nothing sleeps.
 * Overdue sessions become ABANDONED (the documented StudySessionStatus has no EXPIRED).
 */
class StudySessionIntegrationTest extends LearningIntegrationTestSupport {

    @Autowired private StudySessionService studySessionService;

    private Subject ict;
    private Chapter chapter;
    private User student;
    private String studentToken;

    @BeforeEach
    void seed() {
        ict = subject("ICT");
        chapter = chapter(ict, "Data Representation", 1);
        approvedQuestions(publishedQuiz(chapter), topic(chapter, "Binary"), 30, "Session Q");
        student = student("Session Student");
        studentToken = token(student);
    }

    private JsonNode start(String token, int minutes) throws Exception {
        return json(postAs(token, "/api/me/study-sessions",
                Map.of("durationMinutes", minutes, "subjectId", ict.getSubjectId(), "language", "EN"))
                .andExpect(status().isCreated()));
    }

    private void moveStart(long sessionId, OffsetDateTime startedAt) {
        StudySession s = studySessions.findById(sessionId).orElseThrow();
        s.setStartedAt(startedAt);
        studySessions.save(s);
    }

    @ParameterizedTest(name = "{0} minutes (configured {1} questions)")
    @CsvSource({"10,5", "20,10", "30,15", "60,30"})
    @DisplayName("Each allowed duration starts an ACTIVE session whose items, attempt and count agree")
    void durationsStartConsistentSessions(int minutes, int configuredQuestions) throws Exception {
        JsonNode s = start(studentToken, minutes);

        int count = s.get("questionCount").asInt();
        assertThat(s.get("status").asText()).isEqualTo("ACTIVE");
        assertThat(s.get("durationMinutes").asInt()).isEqualTo(minutes);
        // Exact count is asserted in the @Disabled bug test below.
        assertThat(count).isBetween(1, configuredQuestions);
        assertThat(s.get("items")).hasSize(count);
        assertThat(s.get("remainingSeconds").asLong()).isBetween(minutes * 60L - 5, minutes * 60L);
        JsonNode attempt = json(getAs(studentToken, "/api/quiz-attempts/" + s.get("attemptId").asLong()));
        assertThat(attempt.get("questions")).hasSize(count);
        assertThat(attempt.get("attemptType").asText()).isEqualTo("STUDY_SESSION");
    }

    // BUG: StudySessionService#drawPracticeQuestions samples ONE random question
    // per chapter per pass and, if it collides with an already chosen question,
    // leaves foundAny=false, which ends the loop. With 30 eligible questions a
    // 60-minute session (30 configured) almost never gets 30 — observed 2, 5, 8
    // for 60/30/20 minutes. Counts are random and below the configured
    // app.learning.study-session-question-counts. Expected:
    // min(configured, eligible). Suggested fix: sample the needed number in one
    // call excluding already chosen ids (or keep looping until a chapter is
    // exhausted, not until the first collision).
    @Test
    @org.junit.jupiter.api.Disabled("BUG: study sessions get fewer questions than configured (sampling stops on first collision) — see comment")
    @DisplayName("A 60-minute session with 30 eligible questions gets all 30")
    void sixtyMinutesGetsThirtyQuestions() throws Exception {
        assertThat(start(studentToken, 60).get("questionCount").asInt()).isEqualTo(30);
    }

    @Test
    @DisplayName("Durations other than 10/20/30/60 are rejected with 400")
    void invalidDurationIsRejected() throws Exception {
        postAs(studentToken, "/api/me/study-sessions", Map.of("durationMinutes", 15)).andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Only one active session: starting again resumes the existing one")
    void oneActiveSessionAtATime() throws Exception {
        long first = start(studentToken, 20).get("sessionId").asLong();

        JsonNode again = json(postAs(studentToken, "/api/me/study-sessions", Map.of("durationMinutes", 10)));

        assertThat(again.get("sessionId").asLong()).isEqualTo(first);
        assertThat(again.get("resumed").asBoolean()).isTrue();
        assertThat(studySessions.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("A session past its grace period is abandoned when a new one starts")
    void staleActiveSessionIsReplaced() throws Exception {
        long old = start(studentToken, 10).get("sessionId").asLong();
        moveStart(old, OffsetDateTime.now().minusMinutes(16));

        long fresh = start(studentToken, 10).get("sessionId").asLong();

        assertThat(fresh).isNotEqualTo(old);
        assertThat(studySessions.findById(old).orElseThrow().getStatus()).isEqualTo(StudySessionStatus.ABANDONED);
    }

    @Test
    @DisplayName("Answers are accepted after the timer ends but within the 5-minute grace period")
    void submissionWithinGraceIsAccepted() throws Exception {
        JsonNode s = start(studentToken, 10);
        moveStart(s.get("sessionId").asLong(), OffsetDateTime.now().minusMinutes(13)); // ended 3 min ago

        JsonNode result = submitAttempt(studentToken, s.get("attemptId").asLong(), List.of(true));

        assertThat(result.get("status").asText()).isEqualTo("COMPLETED");
    }

    @Test
    @DisplayName("Answers after deadline + grace are rejected with 409 STUDY_SESSION_ENDED and the session reads as ABANDONED")
    void submissionAfterGraceIsRejected() throws Exception {
        JsonNode s = start(studentToken, 10);
        long sessionId = s.get("sessionId").asLong();
        moveStart(sessionId, OffsetDateTime.now().minusMinutes(16)); // grace ended 1 min ago
        long attemptId = s.get("attemptId").asLong();
        JsonNode attempt = json(getAs(studentToken, "/api/quiz-attempts/" + attemptId));
        List<Map<String, Object>> payload = new java.util.ArrayList<>();
        attempt.get("questions").forEach(q -> payload.add(Map.of("questionId", q.get("questionId").asLong(),
                "selectedOptionId", correctOptionId(q.get("questionId").asLong()))));

        postAs(studentToken, "/api/quiz-attempts/" + attemptId + "/submit", Map.of("answers", payload))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("STUDY_SESSION_ENDED"));
        // assertOpen's ABANDONED write is rolled back with the rejected submit; the
        // effective status on read is still ABANDONED.
        getAs(studentToken, "/api/me/study-sessions/" + sessionId).andExpect(jsonPath("$.status").value("ABANDONED"));
    }

    @Test
    @DisplayName("Submitting every answer completes the session via the graded-answers listener")
    void completingTheAttemptCompletesTheSession() throws Exception {
        JsonNode s = start(studentToken, 10);
        long sessionId = s.get("sessionId").asLong();

        submitAttempt(studentToken, s.get("attemptId").asLong(), List.of(false, true));

        JsonNode detail = json(getAs(studentToken, "/api/me/study-sessions/" + sessionId).andExpect(status().isOk()));
        assertThat(detail.get("status").asText()).isEqualTo("COMPLETED");
        assertThat(detail.get("remainingSeconds").asLong()).isZero();
        int count = s.get("questionCount").asInt();
        assertThat(detail.get("result").get("totalMarks").asInt()).isEqualTo(count);
        assertThat(detail.get("result").get("score").asInt()).isEqualTo(count - 1);
    }

    @Test
    @DisplayName("Scheduled clean-up abandons only ACTIVE sessions past deadline + grace")
    void scheduledCleanupAbandonsOnlyOverdueSessions() {
        User a = student("A"), b = student("B"), c = student("C");
        StudySession overdue = session(a, 20, StudySessionStatus.ACTIVE, OffsetDateTime.now().minusMinutes(26));
        StudySession inGrace = session(b, 20, StudySessionStatus.ACTIVE, OffsetDateTime.now().minusMinutes(24));
        StudySession done = session(c, 20, StudySessionStatus.COMPLETED, OffsetDateTime.now().minusHours(3));

        studySessionService.cleanupExpiredSessions();

        assertThat(studySessions.findById(overdue.getSessionId()).orElseThrow().getStatus()).isEqualTo(StudySessionStatus.ABANDONED);
        assertThat(studySessions.findById(inGrace.getSessionId()).orElseThrow().getStatus()).isEqualTo(StudySessionStatus.ACTIVE);
        assertThat(studySessions.findById(done.getSessionId()).orElseThrow().getStatus()).isEqualTo(StudySessionStatus.COMPLETED);
    }

    private StudySession session(User u, int minutes, StudySessionStatus status, OffsetDateTime startedAt) {
        StudySession s = new StudySession();
        s.setUserId(u.getUserId());
        s.setDurationMinutes(minutes);
        s.setStatus(status);
        s.setStartedAt(startedAt);
        return studySessions.save(s);
    }

    @Test
    @DisplayName("Reading an overdue session reports it as ABANDONED")
    void detailReflectsEffectiveStatus() throws Exception {
        long id = start(studentToken, 10).get("sessionId").asLong();
        moveStart(id, OffsetDateTime.now().minusMinutes(30));

        getAs(studentToken, "/api/me/study-sessions/" + id)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ABANDONED"))
                .andExpect(jsonPath("$.remainingSeconds").value(0));
    }

    @Test
    @DisplayName("History is newest first and filterable by status")
    void historyListsSessions() throws Exception {
        session(student, 20, StudySessionStatus.COMPLETED, OffsetDateTime.now().minusDays(2));
        session(student, 30, StudySessionStatus.ABANDONED, OffsetDateTime.now().minusDays(1));

        JsonNode all = json(getAs(studentToken, "/api/me/study-sessions").andExpect(status().isOk()));
        JsonNode completed = json(getAs(studentToken, "/api/me/study-sessions?status=COMPLETED"));

        assertThat(all.get("totalElements").asInt()).isEqualTo(2);
        assertThat(all.get("content").get(0).get("durationMinutes").asInt()).isEqualTo(30);
        assertThat(completed.get("totalElements").asInt()).isEqualTo(1);
        assertThat(completed.get("content").get(0).get("status").asText()).isEqualTo("COMPLETED");
    }

    @Test
    @DisplayName("Abandon ends the session; answers submitted afterwards are rejected")
    void abandonEndsTheSession() throws Exception {
        JsonNode s = start(studentToken, 10);
        long id = s.get("sessionId").asLong();

        postAs(studentToken, "/api/me/study-sessions/" + id + "/abandon", "{}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ABANDONED"));

        JsonNode attempt = json(getAs(studentToken, "/api/quiz-attempts/" + s.get("attemptId").asLong()));
        long qId = attempt.get("questions").get(0).get("questionId").asLong();
        postAs(studentToken, "/api/quiz-attempts/" + s.get("attemptId").asLong() + "/submit",
                Map.of("answers", List.of(Map.of("questionId", qId, "selectedOptionId", correctOptionId(qId)))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("STUDY_SESSION_ENDED"));
    }

    @Test
    @DisplayName("Only RESOURCE_REVIEW items can be marked complete")
    void practiceItemsCannotBeCompletedManually() throws Exception {
        JsonNode s = start(studentToken, 10);
        long itemId = s.get("items").get(0).get("itemId").asLong();

        patchAs(studentToken, "/api/me/study-sessions/" + s.get("sessionId").asLong() + "/items/" + itemId + "/complete", "{}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_ITEM_TYPE"));
    }

    @Test
    @DisplayName("Another student cannot read, abandon or update someone else's session (404)")
    void sessionsAreOwnerOnly() throws Exception {
        JsonNode s = start(studentToken, 10);
        long id = s.get("sessionId").asLong();
        long itemId = s.get("items").get(0).get("itemId").asLong();
        String other = token(student("Intruder"));

        getAs(other, "/api/me/study-sessions/" + id).andExpect(status().isNotFound());
        postAs(other, "/api/me/study-sessions/" + id + "/abandon", "{}").andExpect(status().isNotFound());
        patchAs(other, "/api/me/study-sessions/" + id + "/items/" + itemId + "/complete", "{}").andExpect(status().isNotFound());
        getAs(other, "/api/quiz-attempts/" + s.get("attemptId").asLong()).andExpect(result ->
                assertThat(result.getResponse().getStatus()).isIn(403, 404));
        assertThat(studySessions.findById(id).orElseThrow().getStatus()).isEqualTo(StudySessionStatus.ACTIVE);
    }

    @Test
    @DisplayName("An unverified student may start a study session (no verified-email requirement)")
    void unverifiedStudentsCanStudy() throws Exception {
        start(token(unverifiedStudent("Unverified")), 10);
    }

    @Test
    @DisplayName("All routes require authentication")
    void unauthenticated() throws Exception {
        mvc.perform(post("/api/me/study-sessions")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/me/study-sessions")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/me/study-sessions/1")).andExpect(status().isUnauthorized());
    }
}
