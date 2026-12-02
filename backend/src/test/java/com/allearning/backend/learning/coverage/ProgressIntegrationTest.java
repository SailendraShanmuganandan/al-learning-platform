package com.allearning.backend.learning.coverage;

import com.allearning.backend.academic.entity.Chapter;
import com.allearning.backend.academic.entity.Subject;
import com.allearning.backend.auth.User;
import com.allearning.backend.learning.entity.ChapterTopic;
import com.allearning.backend.learning.entity.Question;
import com.allearning.backend.learning.entity.QuestionDifficulty;
import com.allearning.backend.learning.entity.QuestionStatus;
import com.allearning.backend.learning.entity.Quiz;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Row 1: GET /api/me/progress with the production thresholds
 * (weak &lt; 0.50, strong &gt;= 0.80, window 20, min 5 answers per chapter,
 * a chapter participates with &gt;= 5 eligible approved questions).
 */
class ProgressIntegrationTest extends LearningIntegrationTestSupport {

    private Subject ict;
    private User student;
    private String studentToken;

    @BeforeEach
    void seed() {
        ict = subject("ICT");
        student = student("Progress Student");
        studentToken = token(student);
    }

    /** A chapter with {@code approved} eligible approved questions (plus one pending). */
    private ChapterFixture chapterWith(String name, int order, int approved) {
        Chapter c = chapter(ict, name, order);
        ChapterTopic t = topic(c, name + " topic");
        Quiz quiz = publishedQuiz(c);
        List<Question> qs = approvedQuestions(quiz, t, approved, name + " Q");
        question(quiz, t, name + " pending", QuestionStatus.PENDING, QuestionDifficulty.EASY, "EN", "x");
        return new ChapterFixture(c, quiz, qs);
    }

    private record ChapterFixture(Chapter chapter, Quiz quiz, List<Question> questions) {}

    private JsonNode progress(String token) throws Exception {
        return json(getAs(token, "/api/me/progress").andExpect(status().isOk()));
    }

    private JsonNode chapterNode(JsonNode progress, String name) {
        for (JsonNode s : progress.get("subjects")) {
            for (JsonNode c : s.get("chapters")) {
                if (c.get("chapterName").asText().equals(name)) return c;
            }
        }
        throw new AssertionError("chapter not in response: " + name);
    }

    @Test
    @DisplayName("WEAK / DEVELOPING / STRONG come from the configured 0.50 and 0.80 thresholds")
    void levelsFollowConfiguredThresholds() throws Exception {
        ChapterFixture weak = chapterWith("Weak", 1, 5);
        ChapterFixture developing = chapterWith("Developing", 2, 5);
        ChapterFixture strong = chapterWith("Strong", 3, 5);
        OffsetDateTime now = OffsetDateTime.now();
        completedAttempt(student, weak.quiz(), weak.questions(), results(9, 20), now);        // 0.45
        completedAttempt(student, developing.quiz(), developing.questions(), results(15, 20), now); // 0.75
        completedAttempt(student, strong.quiz(), strong.questions(), results(19, 20), now);   // 0.95

        JsonNode p = progress(studentToken);

        assertThat(chapterNode(p, "Weak").get("state").asText()).isEqualTo("WEAK");
        assertThat(chapterNode(p, "Weak").get("percent").asInt()).isEqualTo(45);
        assertThat(chapterNode(p, "Developing").get("state").asText()).isEqualTo("DEVELOPING");
        assertThat(chapterNode(p, "Strong").get("state").asText()).isEqualTo("STRONG");
        JsonNode overall = p.get("overall");
        assertThat(overall.get("weakCount").asInt()).isEqualTo(1);
        assertThat(overall.get("developingCount").asInt()).isEqualTo(1);
        assertThat(overall.get("strongCount").asInt()).isEqualTo(1);
        assertThat(overall.get("participatingChapters").asInt()).isEqualTo(3);
    }

    @Test
    @DisplayName("Boundaries: exactly 0.50 is DEVELOPING and exactly 0.80 is STRONG")
    void exactThresholdValuesBelongToTheHigherBand() throws Exception {
        ChapterFixture half = chapterWith("Half", 1, 5);
        ChapterFixture eighty = chapterWith("Eighty", 2, 5);
        ChapterFixture justBelowHalf = chapterWith("Below half", 3, 5);
        OffsetDateTime now = OffsetDateTime.now();
        completedAttempt(student, half.quiz(), half.questions(), results(10, 20), now);
        completedAttempt(student, eighty.quiz(), eighty.questions(), results(16, 20), now);
        completedAttempt(student, justBelowHalf.quiz(), justBelowHalf.questions(), results(9, 19), now);

        JsonNode p = progress(studentToken);

        assertThat(chapterNode(p, "Half").get("state").asText()).isEqualTo("DEVELOPING");
        assertThat(chapterNode(p, "Eighty").get("state").asText()).isEqualTo("STRONG");
        assertThat(chapterNode(p, "Below half").get("state").asText()).isEqualTo("WEAK");
    }

    @Test
    @DisplayName("Below 5 answers a participating chapter is NOT_ENOUGH_DATA; exactly 5 is evaluated")
    void minimumAnswersPerChapter() throws Exception {
        ChapterFixture four = chapterWith("Four answers", 1, 5);
        ChapterFixture five = chapterWith("Five answers", 2, 5);
        ChapterFixture none = chapterWith("No answers", 3, 5);
        OffsetDateTime now = OffsetDateTime.now();
        completedAttempt(student, four.quiz(), four.questions(), results(4, 4), now);
        completedAttempt(student, five.quiz(), five.questions(), results(5, 5), now);

        JsonNode p = progress(studentToken);

        JsonNode fourNode = chapterNode(p, "Four answers");
        assertThat(fourNode.get("state").asText()).isEqualTo("NOT_ENOUGH_DATA");
        assertThat(fourNode.get("answerCount").asInt()).isEqualTo(4);
        assertThat(fourNode.get("percent").isNull()).isTrue();
        assertThat(chapterNode(p, "Five answers").get("state").asText()).isEqualTo("STRONG");
        assertThat(chapterNode(p, "No answers").get("state").asText()).isEqualTo("NOT_ENOUGH_DATA");
        assertThat(p.get("overall").get("notEnoughDataCount").asInt()).isEqualTo(2);
    }

    @Test
    @DisplayName("A chapter with fewer than 5 approved questions is NO_QUESTIONS, even with answers")
    void chaptersWithoutEnoughApprovedQuestionsAreNoQuestions() throws Exception {
        ChapterFixture empty = chapterWith("Empty", 1, 0);
        ChapterFixture four = chapterWith("Only four", 2, 4);
        completedAttempt(student, four.quiz(), four.questions(), results(8, 8), OffsetDateTime.now());

        JsonNode p = progress(studentToken);

        assertThat(chapterNode(p, "Empty").get("state").asText()).isEqualTo("NO_QUESTIONS");
        assertThat(chapterNode(p, "Only four").get("state").asText()).isEqualTo("NO_QUESTIONS");
        assertThat(p.get("overall").get("participatingChapters").asInt()).isZero();
        assertThat(p.get("overall").get("totalChapters").asInt()).isEqualTo(2);
    }

    @Test
    @DisplayName("Only the 20 most recent answers count (accuracy window)")
    void onlyTheMostRecentTwentyAnswersCount() throws Exception {
        ChapterFixture c = chapterWith("Window", 1, 5);
        OffsetDateTime now = OffsetDateTime.now();
        completedAttempt(student, c.quiz(), c.questions(), results(0, 10), now.minusDays(2)); // old, all wrong
        completedAttempt(student, c.quiz(), c.questions(), results(20, 20), now);             // recent, all right

        JsonNode node = chapterNode(progress(studentToken), "Window");

        assertThat(node.get("answerCount").asInt()).isEqualTo(20);
        assertThat(node.get("percent").asInt()).isEqualTo(100);
        assertThat(node.get("state").asText()).isEqualTo("STRONG");
    }

    @Test
    @DisplayName("Diagnostic assessment answers count towards chapter progress")
    void diagnosticAnswersCount() throws Exception {
        ChapterFixture c = chapterWith("Diagnosed", 1, 5);
        completedDiagnostic(student, c.questions(), results(2, 6), OffsetDateTime.now());

        JsonNode node = chapterNode(progress(studentToken), "Diagnosed");

        assertThat(node.get("answerCount").asInt()).isEqualTo(6);
        assertThat(node.get("state").asText()).isEqualTo("WEAK");
    }

    @Test
    @DisplayName("Incomplete attempts are ignored")
    void incompleteAttemptsAreIgnored() throws Exception {
        ChapterFixture c = chapterWith("Incomplete", 1, 5);
        var attempt = completedAttempt(student, c.quiz(), c.questions(), results(10, 10), OffsetDateTime.now());
        attempt.setCompletedAt(null);
        attempts.save(attempt);

        assertThat(chapterNode(progress(studentToken), "Incomplete").get("answerCount").asInt()).isZero();
    }

    @Test
    @DisplayName("A student only ever sees their own answers")
    void progressIsScopedToTheCaller() throws Exception {
        ChapterFixture c = chapterWith("Shared", 1, 5);
        User other = student("Other Student");
        completedAttempt(other, c.quiz(), c.questions(), results(0, 20), OffsetDateTime.now());

        JsonNode mine = chapterNode(progress(studentToken), "Shared");
        JsonNode theirs = chapterNode(progress(token(other)), "Shared");

        assertThat(mine.get("answerCount").asInt()).isZero();
        assertThat(mine.get("state").asText()).isEqualTo("NOT_ENOUGH_DATA");
        assertThat(theirs.get("state").asText()).isEqualTo("WEAK");
    }

    @Test
    @DisplayName("Subject filter returns only that subject")
    void subjectFilter() throws Exception {
        chapterWith("ICT chapter", 1, 5);
        Subject maths = subject("Maths");
        Chapter mc = chapter(maths, "Algebra", 1);
        approvedQuestions(publishedQuiz(mc), topic(mc, "Algebra topic"), 5, "Algebra");

        JsonNode p = json(getAs(studentToken, "/api/me/progress?subjectId=" + maths.getSubjectId()).andExpect(status().isOk()));

        List<String> names = new ArrayList<>();
        p.get("subjects").forEach(s -> names.add(s.get("subjectName").asText()));
        assertThat(names).containsExactly("Maths");
    }

    @Test
    @DisplayName("401 without a token")
    void unauthenticatedIsRejected() throws Exception {
        mvc.perform(get("/api/me/progress")).andExpect(status().isUnauthorized());
    }
}
