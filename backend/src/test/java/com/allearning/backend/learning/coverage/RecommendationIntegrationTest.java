package com.allearning.backend.learning.coverage;

import com.allearning.backend.academic.entity.Chapter;
import com.allearning.backend.academic.entity.Subject;
import com.allearning.backend.auth.User;
import com.allearning.backend.learning.entity.ChapterTopic;
import com.allearning.backend.learning.entity.Question;
import com.allearning.backend.learning.entity.Quiz;
import com.allearning.backend.learning.entity.StudentAiAdvice;
import com.allearning.backend.learning.service.RecommendationService;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.OffsetDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Rows 2–3: GET /api/me/recommendations/next, GET /api/me/learning/overview and
 * RecommendationService#getAdviceCandidates against real data. Student AI
 * features are disabled in this context (production default).
 */
class RecommendationIntegrationTest extends LearningIntegrationTestSupport {

    @Autowired private RecommendationService recommendationService;

    private User student;
    private String studentToken;
    private Chapter chapterOne;
    private Quiz quizOne;
    private List<Question> questionsOne;
    private Quiz quizTwo;

    @BeforeEach
    void seed() {
        Subject ict = subject("ICT");
        chapterOne = chapter(ict, "Data Representation", 1);
        ChapterTopic t1 = topic(chapterOne, "Binary");
        quizOne = publishedQuiz(chapterOne);
        questionsOne = approvedQuestions(quizOne, t1, 5, "Binary");
        Chapter chapterTwo = chapter(ict, "Networking", 2);
        quizTwo = publishedQuiz(chapterTwo);
        approvedQuestions(quizTwo, topic(chapterTwo, "OSI"), 5, "OSI");
        student = student("Rec Student");
        studentToken = token(student);
    }

    @Test
    @DisplayName("A brand-new verified student is offered the diagnostic")
    void newStudentGetsTheDiagnostic() throws Exception {
        JsonNode r = json(getAs(studentToken, "/api/me/recommendations/next").andExpect(status().isOk()));

        assertThat(r.get("type").asText()).isEqualTo("TAKE_DIAGNOSTIC");
    }

    @Test
    @DisplayName("After a weak chapter result with no resources, the next step retakes that chapter quiz")
    void weakChapterDrivesTheRecommendation() throws Exception {
        completedAttempt(student, quizOne, questionsOne, results(4, 10), OffsetDateTime.now());

        JsonNode r = json(getAs(studentToken, "/api/me/recommendations/next").andExpect(status().isOk()));

        assertThat(r.get("type").asText()).isEqualTo("TAKE_CHAPTER_QUIZ");
        assertThat(r.get("reasonCode").asText()).isEqualTo("WEAK_TAKE_QUIZ");
        assertThat(r.get("target").get("chapterId").asLong()).isEqualTo(chapterOne.getChapterId());
    }

    @Test
    @DisplayName("Overview: advice is null while student AI features are disabled, even if advice is stored, and no AI call is made")
    void overviewAdviceIsNullWhenAiDisabled() throws Exception {
        studentAiAdvice.save(new StudentAiAdvice(student.getUserId(), "Stored advice", "[]", OffsetDateTime.now()));
        completedAttempt(student, quizOne, questionsOne, results(9, 10), OffsetDateTime.now());

        JsonNode overview = json(getAs(studentToken, "/api/me/learning/overview").andExpect(status().isOk()));

        assertThat(overview.has("advice")).isTrue();
        assertThat(overview.get("advice").isNull()).isTrue();
        assertThat(overview.get("recommendation").get("type").asText()).isNotBlank();
        assertThat(overview.get("progress").get("participatingChapters").asInt()).isEqualTo(2);
        assertThat(aiUsageLogs.count()).isZero();
    }

    @Test
    @DisplayName("Overview reports mistakes and the active study session")
    void overviewSummarisesMistakesAndActiveSession() throws Exception {
        var m = new com.allearning.backend.learning.entity.MistakeRecord(student.getUserId(), questionsOne.get(0).getQuestionId());
        m.setStatus(com.allearning.backend.learning.entity.MistakeStatus.ACTIVE);
        m.setCorrectStreak(0);
        m.setLastAnsweredAt(OffsetDateTime.now());
        mistakes.save(m);
        var s = new com.allearning.backend.learning.entity.StudySession();
        s.setUserId(student.getUserId());
        s.setDurationMinutes(20);
        s.setStatus(com.allearning.backend.learning.entity.StudySessionStatus.ACTIVE);
        s.setStartedAt(OffsetDateTime.now().minusMinutes(5));
        s = studySessions.save(s);

        JsonNode overview = json(getAs(studentToken, "/api/me/learning/overview").andExpect(status().isOk()));

        assertThat(overview.get("mistakes").get("totalActive").asLong()).isEqualTo(1);
        assertThat(overview.get("activeStudySession").get("sessionId").asLong()).isEqualTo(s.getSessionId());
    }

    @Test
    @DisplayName("Advice candidates include the weak chapter's quiz")
    void adviceCandidatesForWeakChapter() {
        completedAttempt(student, quizOne, questionsOne, results(2, 10), OffsetDateTime.now());

        var candidates = recommendationService.getAdviceCandidates(student.getUserId());

        assertThat(candidates).isNotEmpty();
        assertThat(candidates).anySatisfy(c -> {
            assertThat(c.target().chapterId()).isEqualTo(chapterOne.getChapterId());
            assertThat(c.target().quizId()).isEqualTo(quizOne.getQuizId());
        });
    }

    @Test
    @DisplayName("Both endpoints require authentication")
    void unauthenticated() throws Exception {
        mvc.perform(get("/api/me/recommendations/next")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/me/learning/overview")).andExpect(status().isUnauthorized());
    }
}
