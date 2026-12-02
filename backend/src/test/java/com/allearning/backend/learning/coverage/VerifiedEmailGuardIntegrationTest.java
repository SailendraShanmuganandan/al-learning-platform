package com.allearning.backend.learning.coverage;

import com.allearning.backend.academic.entity.Chapter;
import com.allearning.backend.academic.entity.Subject;
import com.allearning.backend.auth.User;
import com.allearning.backend.learning.entity.MistakeRecord;
import com.allearning.backend.learning.entity.MistakeStatus;
import com.allearning.backend.learning.entity.Question;
import com.allearning.backend.learning.entity.QuizAttempt;
import com.allearning.backend.learning.entity.Quiz;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Row 14: only assessment creation (diagnostic / overall quiz) requires a
 * verified email; every other learning flow works for an unverified student.
 */
class VerifiedEmailGuardIntegrationTest extends LearningIntegrationTestSupport {

    private Subject ict;
    private Chapter chapter;
    private Quiz quiz;
    private List<Question> qs;
    private User unverified;
    private String unverifiedToken;

    @BeforeEach
    void seed() {
        ict = subject("ICT");
        chapter = chapter(ict, "Data Representation", 1);
        quiz = publishedQuiz(chapter);
        qs = approvedQuestions(quiz, topic(chapter, "Binary"), 10, "Q");
        unverified = unverifiedStudent("Unverified");
        unverifiedToken = token(unverified);
    }

    @Test
    @DisplayName("Unverified: diagnostic and overall quiz creation are 403 EMAIL_NOT_VERIFIED and nothing is stored")
    void assessmentsRequireVerification() throws Exception {
        postAs(unverifiedToken, "/api/diagnostic-assessments", Map.of(
                "assessmentType", "INITIAL_DIAGNOSTIC", "scopeType", "CHAPTERS", "chapterIds", List.of(chapter.getChapterId())))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("EMAIL_NOT_VERIFIED"));
        postAs(unverifiedToken, "/api/diagnostic-assessments", Map.of("assessmentType", "OVERALL_QUIZ", "scopeType", "ALL_SUBJECTS"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("EMAIL_NOT_VERIFIED"));
        assertThat(assessments.count()).isZero();
    }

    @Test
    @DisplayName("Verified: the same diagnostic request succeeds (201)")
    void verifiedStudentCanCreateAssessments() throws Exception {
        postAs(token(student("Verified")), "/api/diagnostic-assessments", Map.of(
                "assessmentType", "INITIAL_DIAGNOSTIC", "scopeType", "CHAPTERS", "chapterIds", List.of(chapter.getChapterId())))
                .andExpect(status().isCreated());
    }

    @Test
    @DisplayName("Unverified: onboarding status does not offer the diagnostic")
    void onboardingDoesNotOfferDiagnostic() throws Exception {
        getAs(unverifiedToken, "/api/me/diagnostic-assessments/onboarding-status")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.offerInitialDiagnostic").value(false));
    }

    @Test
    @DisplayName("Unverified: chapter quiz, study session and mistake practice all work")
    void otherFlowsAreUnaffected() throws Exception {
        postAs(unverifiedToken, "/api/quizzes/" + quiz.getQuizId() + "/attempts", Map.of("language", "EN"))
                .andExpect(status().isCreated());
        postAs(token(unverifiedStudent("Unverified 2")), "/api/me/study-sessions", Map.of("durationMinutes", 10, "subjectId", ict.getSubjectId()))
                .andExpect(status().isCreated());

        MistakeRecord m = new MistakeRecord(unverified.getUserId(), qs.get(0).getQuestionId());
        m.setStatus(MistakeStatus.ACTIVE);
        m.setCorrectStreak(0);
        m.setLastAnsweredAt(OffsetDateTime.now());
        mistakes.save(m);
        postAs(unverifiedToken, "/api/me/mistakes/practice", Map.of("chapterId", chapter.getChapterId(), "count", 1))
                .andExpect(status().isCreated());
    }

    @Test
    @DisplayName("Unverified: read-only learning endpoints and question reports work")
    void readsAndReportsAreUnaffected() throws Exception {
        QuizAttempt done = completedAttempt(unverified, quiz, qs, results(2, 5), OffsetDateTime.now());

        getAs(unverifiedToken, "/api/me/progress").andExpect(status().isOk());
        getAs(unverifiedToken, "/api/me/recommendations/next").andExpect(status().isOk());
        getAs(unverifiedToken, "/api/me/learning/overview").andExpect(status().isOk());
        getAs(unverifiedToken, "/api/me/mistakes").andExpect(status().isOk());
        getAs(unverifiedToken, "/api/me/analytics/chapters").andExpect(status().isOk());
        getAs(unverifiedToken, "/api/quiz-attempts/" + done.getAttemptId()).andExpect(status().isOk());
        postAs(unverifiedToken, "/api/questions/" + qs.get(0).getQuestionId() + "/reports", Map.of("reason", "UNCLEAR"))
                .andExpect(status().isCreated());
    }
}
