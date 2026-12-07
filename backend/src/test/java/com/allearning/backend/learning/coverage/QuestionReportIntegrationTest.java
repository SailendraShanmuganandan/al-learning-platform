package com.allearning.backend.learning.coverage;

import com.allearning.backend.academic.entity.Chapter;
import com.allearning.backend.auth.User;
import com.allearning.backend.learning.config.LearningProperties;
import com.allearning.backend.learning.entity.ChapterTopic;
import com.allearning.backend.learning.entity.Question;
import com.allearning.backend.learning.entity.QuestionStatus;
import com.allearning.backend.learning.entity.QuizAttempt;
import com.allearning.backend.learning.entity.Quiz;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Rows 5–6: question reports, threshold, reportedByMe, admin flow, low-correct-rate config. */
class QuestionReportIntegrationTest extends LearningIntegrationTestSupport {

    @Autowired private LearningProperties learningProperties;

    private Chapter chapter;
    private Quiz quiz;
    private ChapterTopic topic;
    private Question reported;
    private Question other;

    @BeforeEach
    void seed() {
        chapter = chapter(subject("ICT"), "Networking", 1);
        topic = topic(chapter, "OSI");
        quiz = publishedQuiz(chapter);
        reported = approvedQuestion(quiz, topic, "Which layer routes packets?");
        other = approvedQuestion(quiz, topic, "What is a MAC address?");
    }

    /** A verified student who has answered both questions in a completed attempt. */
    private Answerer answerer(String name) {
        User u = student(name);
        QuizAttempt a = completedAttempt(u, quiz, List.of(reported, other), List.of(false, true), OffsetDateTime.now());
        return new Answerer(u, token(u), a);
    }

    private record Answerer(User user, String token, QuizAttempt attempt) {}

    private org.springframework.test.web.servlet.ResultActions report(String token, Question q, String reason) throws Exception {
        return postAs(token, "/api/questions/" + q.getQuestionId() + "/reports", Map.of("reason", reason, "comment", "Key looks wrong"));
    }

    @Test
    @DisplayName("A student who answered the question can report it (201, OPEN)")
    void createReport() throws Exception {
        Answerer s = answerer("Reporter");

        report(s.token(), reported, "WRONG_ANSWER")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.reportId").isNumber())
                .andExpect(jsonPath("$.status").value("OPEN"));
        assertThat(reports.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("Reporting an unanswered question is 403 NOT_ANSWERED_BY_USER")
    void mustHaveAnsweredTheQuestion() throws Exception {
        report(token(student("Never answered")), reported, "UNCLEAR")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_ANSWERED_BY_USER"));
    }

    @Test
    @DisplayName("One report per student per question: a duplicate is 409 ALREADY_REPORTED")
    void duplicateReportIsRejected() throws Exception {
        Answerer s = answerer("Reporter");
        report(s.token(), reported, "WRONG_ANSWER").andExpect(status().isCreated());

        report(s.token(), reported, "OTHER")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ALREADY_REPORTED"));
        assertThat(reports.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("Validation: reason is required (400); unknown question is 404")
    void validation() throws Exception {
        Answerer s = answerer("Reporter");
        postAs(s.token(), "/api/questions/" + reported.getQuestionId() + "/reports", Map.of("comment", "no reason"))
                .andExpect(status().isBadRequest());
        postAs(s.token(), "/api/questions/999999/reports", Map.of("reason", "OTHER")).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("Three distinct students' open reports send an approved question back to PENDING")
    void thresholdOfThreeDistinctReporters() throws Exception {
        assertThat(learningProperties.getReportThreshold()).isEqualTo(3);
        Answerer a = answerer("A"), b = answerer("B"), c = answerer("C");

        report(a.token(), reported, "WRONG_ANSWER").andExpect(status().isCreated());
        report(b.token(), reported, "UNCLEAR").andExpect(status().isCreated());
        assertThat(questions.findById(reported.getQuestionId()).orElseThrow().getStatus()).isEqualTo(QuestionStatus.APPROVED);

        report(c.token(), reported, "OTHER").andExpect(status().isCreated());

        Question after = questions.findById(reported.getQuestionId()).orElseThrow();
        assertThat(after.getStatus()).isEqualTo(QuestionStatus.PENDING);
        assertThat(after.getApprovedBy()).isNull();
        assertThat(after.getApprovedAt()).isNull();
        assertThat(questions.findById(other.getQuestionId()).orElseThrow().getStatus()).isEqualTo(QuestionStatus.APPROVED);
    }

    @Test
    @DisplayName("Dismissed reports do not count towards the threshold")
    void onlyOpenReportsCount() throws Exception {
        Answerer a = answerer("A"), b = answerer("B"), c = answerer("C");
        report(a.token(), reported, "WRONG_ANSWER");
        long firstId = reports.findAll().get(0).getReportId();
        patchAs(adminToken, "/api/admin/question-reports/" + firstId + "/status", Map.of("status", "DISMISSED")).andExpect(status().isOk());

        report(b.token(), reported, "WRONG_ANSWER");
        report(c.token(), reported, "WRONG_ANSWER");

        assertThat(questions.findById(reported.getQuestionId()).orElseThrow().getStatus()).isEqualTo(QuestionStatus.APPROVED);
    }

    @Test
    @DisplayName("reportedByMe is true only for the reporting student's own reported question")
    void reportedByMeFlag() throws Exception {
        Answerer reporter = answerer("Reporter");
        Answerer bystander = answerer("Bystander");
        report(reporter.token(), reported, "WRONG_ANSWER").andExpect(status().isCreated());

        JsonNode mine = json(getAs(reporter.token(), "/api/quiz-attempts/" + reporter.attempt().getAttemptId()).andExpect(status().isOk()));
        JsonNode theirs = json(getAs(bystander.token(), "/api/quiz-attempts/" + bystander.attempt().getAttemptId()).andExpect(status().isOk()));

        assertThat(flag(mine, reported)).isTrue();
        assertThat(flag(mine, other)).isFalse();
        assertThat(flag(theirs, reported)).isFalse();
    }

    private boolean flag(JsonNode attempt, Question q) {
        for (JsonNode n : attempt.get("questions")) {
            if (n.get("questionId").asLong() == q.getQuestionId()) return n.get("reportedByMe").asBoolean();
        }
        throw new AssertionError("question missing");
    }

    @Test
    @DisplayName("Admin lists reports with filters, reporter details and the Spring page shape")
    void adminListAndFilters() throws Exception {
        Answerer a = answerer("Asha"), b = answerer("Bimal");
        report(a.token(), reported, "WRONG_ANSWER");
        report(b.token(), other, "UNCLEAR");

        JsonNode all = json(getAs(adminToken, "/api/admin/question-reports").andExpect(status().isOk()));
        assertThat(all.get("totalElements").asInt()).isEqualTo(2);
        assertThat(all.has("content") && all.has("totalPages") && all.has("number") && all.has("size")).isTrue();

        JsonNode byQuestion = json(getAs(adminToken, "/api/admin/question-reports?questionId=" + reported.getQuestionId()));
        assertThat(byQuestion.get("totalElements").asInt()).isEqualTo(1);
        JsonNode r = byQuestion.get("content").get(0);
        assertThat(r.get("reporter").get("userId").asLong()).isEqualTo(a.user().getUserId());
        assertThat(r.get("reporter").get("fullName").asText()).isEqualTo("Asha");
        assertThat(r.get("chapterId").asLong()).isEqualTo(chapter.getChapterId());
        assertThat(r.get("questionText").asText()).isEqualTo(reported.getQuestionText());

        assertThat(json(getAs(adminToken, "/api/admin/question-reports?chapterId=" + chapter.getChapterId())).get("totalElements").asInt()).isEqualTo(2);
        assertThat(json(getAs(adminToken, "/api/admin/question-reports?status=RESOLVED")).get("totalElements").asInt()).isZero();
    }

    @Test
    @DisplayName("Admin resolves or dismisses an OPEN report once; further changes are 409")
    void resolveAndDismissFlow() throws Exception {
        Answerer a = answerer("A"), b = answerer("B");
        report(a.token(), reported, "WRONG_ANSWER");
        report(b.token(), reported, "UNCLEAR");
        List<Long> ids = new ArrayList<>();
        reports.findAll().forEach(r -> ids.add(r.getReportId()));

        patchAs(adminToken, "/api/admin/question-reports/" + ids.get(0) + "/status", Map.of("status", "RESOLVED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RESOLVED"))
                .andExpect(jsonPath("$.resolvedBy").value(admin.getUserId()))
                .andExpect(jsonPath("$.resolvedAt").isNotEmpty());
        patchAs(adminToken, "/api/admin/question-reports/" + ids.get(1) + "/status", Map.of("status", "DISMISSED"))
                .andExpect(jsonPath("$.status").value("DISMISSED"));

        patchAs(adminToken, "/api/admin/question-reports/" + ids.get(0) + "/status", Map.of("status", "DISMISSED"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATUS_TRANSITION"));
    }

    @Test
    @DisplayName("Moving a report to OPEN is not a valid transition")
    void cannotReopen() throws Exception {
        report(answerer("A").token(), reported, "WRONG_ANSWER");
        long id = reports.findAll().get(0).getReportId();

        patchAs(adminToken, "/api/admin/question-reports/" + id + "/status", Map.of("status", "OPEN"))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("Students cannot use the admin report endpoints; guests get 401")
    void adminEndpointsAreAdminOnly() throws Exception {
        Answerer s = answerer("Student");
        report(s.token(), reported, "WRONG_ANSWER");
        long id = reports.findAll().get(0).getReportId();

        getAs(s.token(), "/api/admin/question-reports").andExpect(status().isForbidden());
        patchAs(s.token(), "/api/admin/question-reports/" + id + "/status", Map.of("status", "RESOLVED")).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/question-reports")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/questions/" + reported.getQuestionId() + "/reports")).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Effective low-correct-rate config is 10 answers / under 40% (application.properties wins over application.yml)")
    void lowCorrectRateUsesEffectiveConfig() throws Exception {
        assertThat(learningProperties.getLowCorrectRateMinAnswers()).isEqualTo(10);
        assertThat(learningProperties.getLowCorrectRatePercent()).isEqualTo(40);

        Question lowTen = approvedQuestion(quiz, topic, "Low: 3 of 10");
        Question atForty = approvedQuestion(quiz, topic, "Boundary: 4 of 10");
        Question tooFew = approvedQuestion(quiz, topic, "Too few: 0 of 9");
        User s = student("Answerer");
        completedAttempt(s, quiz, List.of(lowTen), results(3, 10), OffsetDateTime.now());
        completedAttempt(s, quiz, List.of(atForty), results(4, 10), OffsetDateTime.now());
        completedAttempt(s, quiz, List.of(tooFew), results(0, 9), OffsetDateTime.now());

        JsonNode page = json(getAs(adminToken, "/api/admin/questions?lowCorrectRate=true&size=50").andExpect(status().isOk()));

        List<String> texts = new ArrayList<>();
        page.get("content").forEach(q -> texts.add(q.get("questionText").asText()));
        assertThat(texts).containsExactly("Low: 3 of 10");
    }
}
