package com.allearning.backend.learning.coverage;

import com.allearning.backend.academic.entity.Chapter;
import com.allearning.backend.academic.entity.Subject;
import com.allearning.backend.auth.User;
import com.allearning.backend.learning.config.LearningProperties;
import com.allearning.backend.learning.entity.ChapterTopic;
import com.allearning.backend.learning.entity.Question;
import com.allearning.backend.learning.entity.Quiz;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.OffsetDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Row 7: /api/admin/learning-analytics overview, chapter and student detail. */
class AdminLearningAnalyticsIntegrationTest extends LearningIntegrationTestSupport {

    @Autowired private LearningProperties learningProperties;
    private int originalCap;

    private Subject ict;
    private Chapter chapterA;
    private Chapter chapterB;
    private ChapterTopic topicA;
    private Quiz quizA;
    private Quiz quizB;
    private List<Question> questionsA;
    private List<Question> questionsB;
    private User s1, s2, s3;

    @BeforeEach
    void seed() {
        originalCap = learningProperties.getAdminAnalyticsMaxStudents();
        ict = subject("ICT");
        chapterA = chapter(ict, "Data Representation", 1);
        topicA = topic(chapterA, "Binary");
        quizA = publishedQuiz(chapterA);
        questionsA = approvedQuestions(quizA, topicA, 5, "A");
        chapterB = chapter(ict, "Networking", 2);
        quizB = publishedQuiz(chapterB);
        questionsB = approvedQuestions(quizB, topic(chapterB, "OSI"), 5, "B");
        s1 = student("Weak Student");
        s2 = student("Strong Student");
        s3 = student("New Student");
    }

    @AfterEach
    void restoreCap() {
        learningProperties.setAdminAnalyticsMaxStudents(originalCap);
    }

    private void seedAnswers() {
        OffsetDateTime now = OffsetDateTime.now();
        completedAttempt(s1, quizA, questionsA, results(4, 20), now);   // 0.20 WEAK
        completedAttempt(s2, quizA, questionsA, results(18, 20), now);  // 0.90 STRONG
        completedAttempt(s3, quizA, questionsA, results(3, 3), now);    // insufficient
        completedAttempt(s1, quizB, questionsB, results(6, 10), now);   // 0.60 DEVELOPING
    }

    private JsonNode chapterRow(JsonNode overview, Chapter c) {
        for (JsonNode n : overview.get("chapters")) if (n.get("chapterId").asLong() == c.getChapterId()) return n;
        throw new AssertionError("chapter missing");
    }

    @Test
    @DisplayName("Overview aggregates levels, averages and answer counts across students")
    void overviewAggregates() throws Exception {
        seedAnswers();

        JsonNode o = json(getAs(adminToken, "/api/admin/learning-analytics/overview").andExpect(status().isOk()));

        assertThat(o.get("totalStudentsWithAnyData").asLong()).isEqualTo(3);
        assertThat(o.get("totalGradedAnswers").asLong()).isEqualTo(53);
        JsonNode a = chapterRow(o, chapterA);
        assertThat(a.get("studentsWithData").asInt()).isEqualTo(2);
        assertThat(a.get("weakCount").asInt()).isEqualTo(1);
        assertThat(a.get("strongCount").asInt()).isEqualTo(1);
        assertThat(a.get("weakPercent").asDouble()).isEqualTo(50.0);
        assertThat(a.get("averageAccuracy").asDouble()).isCloseTo(0.55, within(1e-9));
        assertThat(a.get("totalGradedAnswers").asLong()).isEqualTo(43);
        JsonNode b = chapterRow(o, chapterB);
        assertThat(b.get("developingCount").asInt()).isEqualTo(1);
        assertThat(b.get("weakPercent").asDouble()).isZero();
        // weakPercent descending: A (50%) before B (0%)
        assertThat(o.get("chapters").get(0).get("chapterId").asLong()).isEqualTo(chapterA.getChapterId());
    }

    @Test
    @DisplayName("An empty dataset returns zeros, not errors")
    void emptyDataset() throws Exception {
        getAs(adminToken, "/api/admin/learning-analytics/overview")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalStudentsWithAnyData").value(0))
                .andExpect(jsonPath("$.totalGradedAnswers").value(0));
        JsonNode o = json(getAs(adminToken, "/api/admin/learning-analytics/overview"));
        for (JsonNode c : o.get("chapters")) {
            assertThat(c.get("studentsWithData").asInt()).isZero();
            assertThat(c.get("weakPercent").isNull()).isTrue();
        }
    }

    @Test
    @DisplayName("No students at all also returns an empty overview")
    void noStudents() throws Exception {
        users.findAll().stream().filter(u -> u.getRole() == com.allearning.backend.auth.UserRole.STUDENT).forEach(users::delete);

        getAs(adminToken, "/api/admin/learning-analytics/overview")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.chapters").isEmpty());
    }

    @Test
    @DisplayName("admin-analytics-max-students caps how many students are analysed")
    void studentCap() throws Exception {
        users.delete(s3);
        OffsetDateTime now = OffsetDateTime.now();
        completedAttempt(s1, quizA, questionsA, results(4, 20), now);
        completedAttempt(s2, quizA, questionsA, results(18, 7), now);
        learningProperties.setAdminAnalyticsMaxStudents(1);

        JsonNode o = json(getAs(adminToken, "/api/admin/learning-analytics/overview").andExpect(status().isOk()));

        assertThat(o.get("totalStudentsWithAnyData").asLong()).isEqualTo(1);
        assertThat(o.get("totalGradedAnswers").asLong()).isIn(20L, 7L);
    }

    @Test
    @DisplayName("Subject filter limits the chapters")
    void subjectFilter() throws Exception {
        seedAnswers();
        Subject other = subject("Maths");

        JsonNode o = json(getAs(adminToken, "/api/admin/learning-analytics/overview?subjectId=" + other.getSubjectId()).andExpect(status().isOk()));

        assertThat(o.get("chapters")).isEmpty();
    }

    @Test
    @DisplayName("Chapter detail lists topics and the hardest questions (>= 5 answers), hardest first")
    void chapterDetail() throws Exception {
        OffsetDateTime now = OffsetDateTime.now();
        completedAttempt(s1, quizA, List.of(questionsA.get(0)), results(1, 6), now);  // 17%
        completedAttempt(s2, quizA, List.of(questionsA.get(1)), results(5, 6), now);  // 83%
        completedAttempt(s3, quizA, List.of(questionsA.get(2)), results(0, 4), now);  // too few answers

        JsonNode d = json(getAs(adminToken, "/api/admin/learning-analytics/chapters/" + chapterA.getChapterId()).andExpect(status().isOk()));

        assertThat(d.get("chapterName").asText()).isEqualTo("Data Representation");
        assertThat(d.get("topics").get(0).get("topicName").asText()).isEqualTo("Binary");
        JsonNode hardest = d.get("hardestQuestions");
        assertThat(hardest).hasSize(2);
        assertThat(hardest.get(0).get("questionId").asLong()).isEqualTo(questionsA.get(0).getQuestionId());
        assertThat(hardest.get(0).get("answerCount").asLong()).isEqualTo(6);
        assertThat(hardest.get(0).get("correctRate").asDouble()).isLessThan(hardest.get(1).get("correctRate").asDouble());
    }

    @Test
    @DisplayName("Student detail shows that student's chapter levels and activity; unknown ids are 404")
    void studentDetail() throws Exception {
        seedAnswers();

        JsonNode d = json(getAs(adminToken, "/api/admin/learning-analytics/students/" + s1.getUserId()).andExpect(status().isOk()));

        assertThat(d.get("userId").asLong()).isEqualTo(s1.getUserId());
        assertThat(d.get("fullName").asText()).isEqualTo("Weak Student");
        assertThat(d.has("chapterPerformances") && d.has("weakAreas") && d.has("mistakeSummary") && d.has("recentActivities")).isTrue();
        String levelA = null;
        for (JsonNode p : d.get("chapterPerformances")) if (p.get("chapterId").asLong() == chapterA.getChapterId()) levelA = p.get("level").asText();
        assertThat(levelA).isEqualTo("WEAK");
        assertThat(d.get("recentActivities")).hasSize(2);
        getAs(adminToken, "/api/admin/learning-analytics/students/999999").andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("Students get 403 and guests 401 on every analytics endpoint")
    void adminOnly() throws Exception {
        String studentToken = token(s1);
        getAs(studentToken, "/api/admin/learning-analytics/overview").andExpect(status().isForbidden());
        getAs(studentToken, "/api/admin/learning-analytics/chapters/" + chapterA.getChapterId()).andExpect(status().isForbidden());
        getAs(studentToken, "/api/admin/learning-analytics/students/" + s1.getUserId()).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/learning-analytics/overview")).andExpect(status().isUnauthorized());
    }
}
