package com.allearning.backend.learning.coverage;

import com.allearning.backend.academic.entity.Chapter;
import com.allearning.backend.auth.User;
import com.allearning.backend.learning.entity.Question;
import com.allearning.backend.learning.entity.Quiz;
import com.allearning.backend.learning.entity.StudentAiAdvice;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Student AI features with AI_STUDENT_FEATURES_ENABLED=false (the production
 * default and the shared context's setting): every student AI surface is off
 * and no AI call is made (AiService records every call in ai_usage_log).
 */
class StudentAiDisabledIntegrationTest extends LearningIntegrationTestSupport {

    @Test
    @DisplayName("Mistake explanation is 404 and no AI call is made")
    void mistakeExplanationIs404() throws Exception {
        Chapter c = chapter(subject("ICT"), "Data Representation", 1);
        Quiz quiz = publishedQuiz(c);
        Question q = approvedQuestion(quiz, topic(c, "Binary"), "Q");
        User s = student("S");
        completedAttempt(s, quiz, List.of(q), List.of(false), OffsetDateTime.now());

        postAs(token(s), "/api/questions/" + q.getQuestionId() + "/mistake-explanation",
                Map.of("selectedOptionId", wrongOptionId(q.getQuestionId())))
                .andExpect(status().isNotFound());
        assertThat(aiUsageLogs.count()).isZero();
    }

    @Test
    @DisplayName("/api/me/learning/advice returns {\"advice\": null} even when advice is stored")
    void learningAdviceIsNull() throws Exception {
        User s = student("S");
        studentAiAdvice.save(new StudentAiAdvice(s.getUserId(), "Stored advice", "[]", OffsetDateTime.now()));

        getAs(token(s), "/api/me/learning/advice")
                .andExpect(status().isOk())
                .andExpect(content().json("{\"advice\":null}"));
    }

    @Test
    @DisplayName("/api/me/study-advice is 204 No Content")
    void studyAdviceIs204() throws Exception {
        getAs(token(student("S")), "/api/me/study-advice").andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("/api/ai/status exposes studentFeaturesEnabled=false")
    void statusShowsDisabled() throws Exception {
        getAs(token(student("S")), "/api/ai/status")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.studentFeaturesEnabled").value(false));
    }

    @Test
    @DisplayName("Submitting graded work triggers no AI call")
    void gradedWorkMakesNoAiCall() throws Exception {
        Chapter c = chapter(subject("ICT"), "Data Representation", 1);
        Quiz quiz = publishedQuiz(c);
        approvedQuestions(quiz, topic(c, "Binary"), 10, "Q");
        String t = token(student("S"));
        long attemptId = json(postAs(t, "/api/quizzes/" + quiz.getQuizId() + "/attempts", Map.of("language", "EN"))).get("attemptId").asLong();

        submitAttempt(t, attemptId, List.of(false));

        assertThat(aiUsageLogs.count()).isZero();
        assertThat(studentAiAdvice.count()).isZero();
    }
}
