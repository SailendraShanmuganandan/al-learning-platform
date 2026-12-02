package com.allearning.backend.learning.coverage;

import com.allearning.backend.academic.entity.Chapter;
import com.allearning.backend.auth.User;
import com.allearning.backend.learning.entity.Question;
import com.allearning.backend.learning.entity.Quiz;
import com.allearning.backend.learning.entity.StudentAiAdvice;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Student AI features with AI_STUDENT_FEATURES_ENABLED=true and the mock
 * provider (no network). Own context and H2 database. Data is seeded directly
 * (no graded submissions) so the async advice listener never races the tests.
 */
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:learningcoverageaidb;DB_CLOSE_DELAY=-1;MODE=PostgreSQL;DATABASE_TO_UPPER=false",
        "app.ai.student-features-enabled=true"
})
class StudentAiEnabledIntegrationTest extends LearningIntegrationTestSupport {

    @Test
    @DisplayName("Mistake explanation works for a wrongly answered question using the mock provider")
    void mistakeExplanationWorks() throws Exception {
        Chapter c = chapter(subject("ICT"), "Data Representation", 1);
        Quiz quiz = publishedQuiz(c);
        Question q = approvedQuestion(quiz, topic(c, "Binary"), "Convert 1010 to decimal");
        User s = student("S");
        completedAttempt(s, quiz, List.of(q), List.of(false), OffsetDateTime.now());

        JsonNode r = json(postAs(token(s), "/api/questions/" + q.getQuestionId() + "/mistake-explanation",
                Map.of("selectedOptionId", wrongOptionId(q.getQuestionId())))
                .andExpect(status().isOk()));

        assertThat(r.get("explanation").asText()).isNotBlank();
        assertThat(aiUsageLogs.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("/api/me/learning/advice returns the stored advice")
    void learningAdviceReturnsStoredAdvice() throws Exception {
        User s = student("S");
        studentAiAdvice.save(new StudentAiAdvice(s.getUserId(), "Practise binary daily", "[]", OffsetDateTime.now()));

        getAs(token(s), "/api/me/learning/advice")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.advice").value("Practise binary daily"));
        getAs(token(s), "/api/me/learning/overview")
                .andExpect(jsonPath("$.advice").value("Practise binary daily"));
    }

    @Test
    @DisplayName("/api/ai/status exposes studentFeaturesEnabled=true")
    void statusShowsEnabled() throws Exception {
        getAs(token(student("S")), "/api/ai/status")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.studentFeaturesEnabled").value(true))
                .andExpect(jsonPath("$.provider").value("mock"));
    }

    @Test
    @DisplayName("Admins cannot call the student-only explanation endpoint")
    void adminForbidden() throws Exception {
        postAs(adminToken, "/api/questions/1/mistake-explanation", Map.of("selectedOptionId", 1)).andExpect(status().isForbidden());
    }
}
