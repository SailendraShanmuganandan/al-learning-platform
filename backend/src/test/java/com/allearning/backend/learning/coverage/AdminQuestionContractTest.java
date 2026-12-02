package com.allearning.backend.learning.coverage;

import com.allearning.backend.academic.entity.Chapter;
import com.allearning.backend.learning.entity.ChapterTopic;
import com.allearning.backend.learning.entity.Question;
import com.allearning.backend.learning.entity.QuestionDifficulty;
import com.allearning.backend.learning.entity.QuestionStatus;
import com.allearning.backend.learning.entity.Quiz;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Row 15 / audit (a)-(c): the exact JSON the admin question form builds
 * (frontend AdminQuestionFormPage: optionText, optionOrder from 1, isCorrect,
 * saveMode) and the real bulk-status response shape.
 */
class AdminQuestionContractTest extends LearningIntegrationTestSupport {

    private Chapter chapter;
    private ChapterTopic topic;
    private Quiz quiz;

    @BeforeEach
    void seed() {
        chapter = chapter(subject("ICT"), "Data Representation", 1);
        topic = topic(chapter, "Binary");
        quiz = publishedQuiz(chapter);
    }

    /** Mirrors the frontend's create payload. */
    private String formPayload(String saveMode, Long topicId, String questionText, String optionsJson) {
        return """
                {"topicId": %s, "questionText": %s, "difficulty": "MEDIUM", "language": "EN",
                 "explanation": "1010 = 8 + 2", "saveMode": "%s", "options": %s}
                """.formatted(topicId == null ? "null" : topicId.toString(),
                questionText == null ? "null" : "\"" + questionText + "\"", saveMode, optionsJson);
    }

    private static final String FOUR_OPTIONS = """
            [{"optionText":"8","optionOrder":1,"isCorrect":false},
             {"optionText":"10","optionOrder":2,"isCorrect":true},
             {"optionText":"12","optionOrder":3,"isCorrect":false},
             {"optionText":"2","optionOrder":4,"isCorrect":false}]""";

    private String url() { return "/api/admin/chapters/" + chapter.getChapterId() + "/questions"; }

    @Test
    @DisplayName("The frontend create payload (PENDING) returns 201 with the options echoed back")
    void createPendingFromFormPayload() throws Exception {
        JsonNode created = json(postAs(adminToken, url(), formPayload("PENDING", topic.getTopicId(), "What is 1010 in decimal?", FOUR_OPTIONS))
                .andExpect(status().isCreated()));

        assertThat(created.get("status").asText()).isEqualTo("PENDING");
        assertThat(created.get("questionText").asText()).isEqualTo("What is 1010 in decimal?");
        JsonNode options = created.get("options");
        assertThat(options).hasSize(4);
        assertThat(options.get(1).get("optionText").asText()).isEqualTo("10");
        assertThat(options.get(1).get("optionOrder").asInt()).isEqualTo(2);
        assertThat(options.get(1).get("isCorrect").asBoolean()).isTrue();
        assertThat(options.get(0).has("optionId")).isTrue();
    }

    @Test
    @DisplayName("Save & approve with a topic and exactly one correct option returns 201 APPROVED")
    void createApproved() throws Exception {
        postAs(adminToken, url(), formPayload("APPROVED", topic.getTopicId(), "Approved Q", FOUR_OPTIONS))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("APPROVED"));
    }

    @Test
    @DisplayName("Six options (the form maximum) are accepted")
    void sixOptions() throws Exception {
        String six = """
                [{"optionText":"A","optionOrder":1,"isCorrect":true},{"optionText":"B","optionOrder":2,"isCorrect":false},
                 {"optionText":"C","optionOrder":3,"isCorrect":false},{"optionText":"D","optionOrder":4,"isCorrect":false},
                 {"optionText":"E","optionOrder":5,"isCorrect":false},{"optionText":"F","optionOrder":6,"isCorrect":false}]""";
        postAs(adminToken, url(), formPayload("PENDING", topic.getTopicId(), "Six", six))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.options.length()").value(6));
    }

    @Test
    @DisplayName("Bean-validation errors return 400 with per-field messages")
    void fieldErrors() throws Exception {
        postAs(adminToken, url(), formPayload("PENDING", topic.getTopicId(), "  ", FOUR_OPTIONS))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.questionText").value("Question text cannot be empty"));
        postAs(adminToken, url(), formPayload("PENDING", topic.getTopicId(), "No options", "[]"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.options").value("At least two options are required"));
        postAs(adminToken, url(), """
                {"questionText":"No difficulty","saveMode":"PENDING","options":%s}""".formatted(FOUR_OPTIONS))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.difficulty").value("Difficulty is required"));
        postAs(adminToken, url(), formPayload("PENDING", topic.getTopicId(), "Blank option",
                "[{\"optionText\":\"\",\"optionOrder\":1,\"isCorrect\":true},{\"optionText\":\"B\",\"optionOrder\":2,\"isCorrect\":false}]"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Service rules: fewer than 2 options is 400; approving needs exactly one correct option and a topic")
    void serviceRules() throws Exception {
        postAs(adminToken, url(), formPayload("PENDING", topic.getTopicId(), "One option",
                "[{\"optionText\":\"Only\",\"optionOrder\":1,\"isCorrect\":true}]"))
                .andExpect(status().isBadRequest());
        String twoCorrect = "[{\"optionText\":\"A\",\"optionOrder\":1,\"isCorrect\":true},{\"optionText\":\"B\",\"optionOrder\":2,\"isCorrect\":true}]";
        postAs(adminToken, url(), formPayload("APPROVED", topic.getTopicId(), "Two correct", twoCorrect))
                .andExpect(status().isBadRequest());
        String noneCorrect = "[{\"optionText\":\"A\",\"optionOrder\":1,\"isCorrect\":false},{\"optionText\":\"B\",\"optionOrder\":2,\"isCorrect\":false}]";
        postAs(adminToken, url(), formPayload("APPROVED", topic.getTopicId(), "None correct", noneCorrect))
                .andExpect(status().isBadRequest());
        postAs(adminToken, url(), formPayload("APPROVED", null, "No topic", FOUR_OPTIONS))
                .andExpect(status().isBadRequest());
        assertThat(questions.count()).isZero();
    }

    @Test
    @DisplayName("Students cannot create questions")
    void studentsForbidden() throws Exception {
        postAs(token(student("S")), url(), formPayload("PENDING", topic.getTopicId(), "Q", FOUR_OPTIONS))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Bulk status responds with { updatedIds, skipped: [{ id, reason }] }")
    void bulkStatusShape() throws Exception {
        Question ok = question(quiz, topic, "Valid pending", QuestionStatus.PENDING, QuestionDifficulty.EASY, "EN", "x");
        Question noTopic = question(quiz, null, "Pending without topic", QuestionStatus.PENDING, QuestionDifficulty.EASY, "EN", "x");

        JsonNode r = json(postAs(adminToken, "/api/admin/questions/bulk-status",
                Map.of("questionIds", List.of(ok.getQuestionId(), noTopic.getQuestionId(), 999999L), "targetStatus", "APPROVED"))
                .andExpect(status().isOk()));

        assertThat(r.fieldNames()).toIterable().containsExactlyInAnyOrder("updatedIds", "skipped");
        assertThat(r.get("updatedIds")).hasSize(1);
        assertThat(r.get("updatedIds").get(0).asLong()).isEqualTo(ok.getQuestionId());
        assertThat(r.get("skipped")).hasSize(2);
        for (JsonNode s : r.get("skipped")) {
            assertThat(s.fieldNames()).toIterable().containsExactlyInAnyOrder("id", "reason");
            assertThat(s.get("reason").asText()).isNotBlank();
        }
    }
}
