package com.allearning.backend.learning.coverage;

import com.allearning.backend.academic.entity.Chapter;
import com.allearning.backend.academic.entity.Subject;
import com.allearning.backend.learning.entity.Quiz;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Row 10: starting a chapter attempt or an assessment without enough eligible
 * approved questions is HTTP 409 with code NOT_ENOUGH_QUESTIONS, through the
 * real HTTP layer (defaults: 10 per attempt, min 5 eligible, 2 per chapter
 * for assessments).
 */
class InsufficientQuestionsIntegrationTest extends LearningIntegrationTestSupport {

    private Subject ict;
    private String studentToken;

    @BeforeEach
    void seed() {
        ict = subject("ICT");
        studentToken = token(student("Student"));
    }

    private Quiz quizWith(String name, int order, int approved) {
        Chapter c = chapter(ict, name, order);
        Quiz q = publishedQuiz(c);
        approvedQuestions(q, topic(c, name + " topic"), approved, name);
        return q;
    }

    @Test
    @DisplayName("Chapter attempt with fewer eligible questions than the attempt size is 409 NOT_ENOUGH_QUESTIONS")
    void chapterAttemptShortage() throws Exception {
        Quiz quiz = quizWith("Thin", 1, 3);

        postAs(studentToken, "/api/quizzes/" + quiz.getQuizId() + "/attempts", Map.of("language", "EN"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NOT_ENOUGH_QUESTIONS"))
                .andExpect(jsonPath("$.status").value(409));
        assertThat(attempts.count()).isZero();
    }

    @Test
    @DisplayName("Language matters: 10 English questions cannot start a Sinhala attempt")
    void languageShortage() throws Exception {
        Quiz quiz = quizWith("English only", 1, 10);

        postAs(studentToken, "/api/quizzes/" + quiz.getQuizId() + "/attempts", Map.of("language", "SI"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NOT_ENOUGH_QUESTIONS"));
    }

    @Test
    @DisplayName("With enough questions the attempt starts (201)")
    void enoughQuestionsStarts() throws Exception {
        Quiz quiz = quizWith("Full", 1, 10);

        postAs(studentToken, "/api/quizzes/" + quiz.getQuizId() + "/attempts", Map.of("language", "EN"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.questions.length()").value(10));
    }

    // BUG: GET /api/quizzes/{id} reports available=true once 5 questions are
    // eligible (min-eligible-questions), but POST /attempts requests exactly
    // attempt-question-count (10) and QuestionSamplingService#sampleForChapter
    // throws when fewer exist. Chapters with 5-9 approved questions are
    // advertised as available but cannot be started (409). Expected: an
    // available quiz starts, with min(attempt-question-count, eligible)
    // questions. Suggested fix: request Math.min(configured, eligible) in
    // QuizAttemptService when eligible >= min-eligible-questions.
    @Test
    @Disabled("BUG: quizzes with 5-9 eligible questions are 'available' but starting them returns 409 — see comment")
    @DisplayName("An available quiz with 6 eligible questions can be started")
    void availableQuizCanBeStarted() throws Exception {
        Quiz quiz = quizWith("Six", 1, 6);
        getAs(studentToken, "/api/quizzes/" + quiz.getQuizId()).andExpect(jsonPath("$.available").value(true));

        postAs(studentToken, "/api/quizzes/" + quiz.getQuizId() + "/attempts", Map.of("language", "EN"))
                .andExpect(status().isCreated());
    }

    @Test
    @DisplayName("Diagnostic over a chapter with fewer than 2 eligible questions is 409")
    void diagnosticShortage() throws Exception {
        Quiz quiz = quizWith("One question", 1, 1);
        Long chapterId = quizzes.findById(quiz.getQuizId()).orElseThrow().getChapterId();

        postAs(studentToken, "/api/diagnostic-assessments", Map.of(
                "assessmentType", "INITIAL_DIAGNOSTIC", "scopeType", "CHAPTERS", "chapterIds", List.of(chapterId), "language", "EN"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NOT_ENOUGH_QUESTIONS"));
        assertThat(assessments.count()).isZero();
    }

    @Test
    @DisplayName("Overall quiz with no eligible questions anywhere is 409")
    void overallQuizShortage() throws Exception {
        quizWith("Empty", 1, 0);

        postAs(studentToken, "/api/diagnostic-assessments", Map.of(
                "assessmentType", "OVERALL_QUIZ", "scopeType", "ALL_SUBJECTS", "language", "EN"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NOT_ENOUGH_QUESTIONS"));
    }

    @Test
    @DisplayName("Overall quiz across chapters that all have questions starts (201)")
    void overallQuizStarts() throws Exception {
        quizWith("A", 1, 5);
        quizWith("B", 2, 5);

        postAs(studentToken, "/api/diagnostic-assessments", Map.of(
                "assessmentType", "OVERALL_QUIZ", "scopeType", "ALL_SUBJECTS", "language", "EN"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.questions.length()").value(4));
    }

    // BUG: AssessmentService resolves ALL_SUBJECTS (and SUBJECT) scope to every
    // ACTIVE chapter, then sampleForAssessment throws if ANY of them has fewer
    // than assessment-questions-per-chapter eligible questions. Adding a new
    // chapter that has no questions yet makes the overall quiz and broad
    // diagnostics fail with 409 for every student. Expected: only participating
    // chapters (>= min-eligible-questions) are in scope, as in progress and
    // recommendations. Suggested fix: filter targetChapterIds with
    // questionEligibility::isChapterParticipating for SUBJECT/ALL_SUBJECTS.
    @Test
    @Disabled("BUG: one active chapter without questions breaks the overall quiz for everyone (409) — see comment")
    @DisplayName("An empty new chapter does not block the overall quiz")
    void emptyChapterDoesNotBlockOverallQuiz() throws Exception {
        quizWith("Ready", 1, 10);
        quizWith("Brand new", 2, 0);

        postAs(studentToken, "/api/diagnostic-assessments", Map.of(
                "assessmentType", "OVERALL_QUIZ", "scopeType", "ALL_SUBJECTS", "language", "EN"))
                .andExpect(status().isCreated());
    }
}
