package com.allearning.backend.learning.coverage;

import com.allearning.backend.academic.entity.Chapter;
import com.allearning.backend.academic.entity.Subject;
import com.allearning.backend.auth.User;
import com.allearning.backend.learning.entity.MistakeRecord;
import com.allearning.backend.learning.entity.MistakeStatus;
import com.allearning.backend.learning.entity.Question;
import com.allearning.backend.learning.entity.Quiz;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Row 13: responses for work in progress never reveal answers (checked on the
 * raw JSON text), while results after submission include them.
 */
class AnswerLeakSecurityIntegrationTest extends LearningIntegrationTestSupport {

    private static final List<String> SECRET_KEYS = List.of("\"isCorrect\"", "\"correctOptionId\"", "\"explanation\"", "\"sourceExcerpt\"");

    private Subject ict;
    private Chapter chapter;
    private Quiz quiz;
    private List<Question> qs;
    private User student;
    private String studentToken;

    @BeforeEach
    void seed() {
        ict = subject("ICT");
        chapter = chapter(ict, "Data Representation", 1);
        quiz = publishedQuiz(chapter);
        qs = approvedQuestions(quiz, topic(chapter, "Binary"), 10, "Leak");
        student = student("Student");
        studentToken = token(student);
    }

    private static void assertNoAnswers(String rawJson, String what) {
        for (String key : SECRET_KEYS) {
            assertThat(rawJson).as(what + " must not contain " + key).doesNotContain(key);
        }
        assertThat(rawJson).as(what + " must not contain the option marker text").doesNotContain("Because ");
    }

    private String raw(org.springframework.test.web.servlet.ResultActions a) throws Exception {
        return a.andReturn().getResponse().getContentAsString();
    }

    @Test
    @DisplayName("Chapter attempt: start and in-progress GET hide answers; the submitted result shows them")
    void chapterAttempt() throws Exception {
        String started = raw(postAs(studentToken, "/api/quizzes/" + quiz.getQuizId() + "/attempts", Map.of("language", "EN"))
                .andExpect(status().isCreated()));
        long attemptId = mapper.readTree(started).get("attemptId").asLong();
        assertNoAnswers(started, "attempt start");
        assertNoAnswers(raw(getAs(studentToken, "/api/quiz-attempts/" + attemptId)), "in-progress attempt");

        JsonNode result = submitAttempt(studentToken, attemptId, List.of(false, true));

        JsonNode first = result.get("questions").get(0);
        assertThat(first.has("correctOptionId")).isTrue();
        assertThat(first.has("isCorrect")).isTrue();
        assertThat(first.get("explanation").asText()).startsWith("Because ");
    }

    @Test
    @DisplayName("Assessment: create and in-progress GET hide answers; the submitted result shows them")
    void assessment() throws Exception {
        String created = raw(postAs(studentToken, "/api/diagnostic-assessments", Map.of(
                "assessmentType", "INITIAL_DIAGNOSTIC", "scopeType", "CHAPTERS", "chapterIds", List.of(chapter.getChapterId()), "language", "EN"))
                .andExpect(status().isCreated()));
        JsonNode node = mapper.readTree(created);
        long id = node.get("assessmentId").asLong();
        assertNoAnswers(created, "assessment create");
        assertNoAnswers(raw(getAs(studentToken, "/api/diagnostic-assessments/" + id)), "in-progress assessment");

        List<Map<String, Object>> payload = new java.util.ArrayList<>();
        node.get("questions").forEach(q -> payload.add(Map.of("questionId", q.get("questionId").asLong(),
                "selectedOptionId", correctOptionId(q.get("questionId").asLong()))));
        JsonNode result = json(postAs(studentToken, "/api/diagnostic-assessments/" + id + "/submit", Map.of("answers", payload))
                .andExpect(status().isOk()));

        assertThat(result.get("questions").get(0).has("correctOptionId")).isTrue();
        assertThat(result.get("questions").get(0).get("explanation").asText()).startsWith("Because ");
    }

    @Test
    @DisplayName("Study session: create response and its in-progress attempt hide answers")
    void studySession() throws Exception {
        String created = raw(postAs(studentToken, "/api/me/study-sessions", Map.of("durationMinutes", 10, "subjectId", ict.getSubjectId()))
                .andExpect(status().isCreated()));
        long attemptId = mapper.readTree(created).get("attemptId").asLong();
        long sessionId = mapper.readTree(created).get("sessionId").asLong();

        assertNoAnswers(created, "study session create");
        assertNoAnswers(raw(getAs(studentToken, "/api/me/study-sessions/" + sessionId)), "study session detail");
        assertNoAnswers(raw(getAs(studentToken, "/api/quiz-attempts/" + attemptId)), "study session attempt");
    }

    @Test
    @DisplayName("Mistake practice: the practice attempt hides answers until submitted")
    void mistakePractice() throws Exception {
        for (Question q : qs.subList(0, 3)) {
            MistakeRecord m = new MistakeRecord(student.getUserId(), q.getQuestionId());
            m.setStatus(MistakeStatus.ACTIVE);
            m.setCorrectStreak(0);
            m.setLastAnsweredAt(OffsetDateTime.now().minusDays(1));
            mistakes.save(m);
        }

        String created = raw(postAs(studentToken, "/api/me/mistakes/practice", Map.of("chapterId", chapter.getChapterId(), "count", 3, "language", "EN"))
                .andExpect(status().isCreated()));
        long attemptId = mapper.readTree(created).get("attemptId").asLong();

        assertNoAnswers(created, "mistake practice create");
        assertNoAnswers(raw(getAs(studentToken, "/api/quiz-attempts/" + attemptId)), "mistake practice in progress");
        assertThat(mapper.readTree(created).get("attemptType").asText()).isEqualTo("MISTAKE_PRACTICE");

        JsonNode result = submitAttempt(studentToken, attemptId, List.of(true));
        assertThat(result.get("questions").get(0).has("correctOptionId")).isTrue();
    }
}
