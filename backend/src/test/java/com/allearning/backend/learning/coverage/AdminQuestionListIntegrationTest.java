package com.allearning.backend.learning.coverage;

import com.allearning.backend.academic.entity.Chapter;
import com.allearning.backend.academic.entity.Subject;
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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Rows 9 and 12: GET /api/admin/questions filters, page shape, summary fields; quiz pendingCount. */
class AdminQuestionListIntegrationTest extends LearningIntegrationTestSupport {

    private Subject ict;
    private Chapter dataRep;
    private Chapter networking;
    private ChapterTopic binary;
    private ChapterTopic hex;
    private Quiz dataQuiz;
    private Quiz netQuiz;

    @BeforeEach
    void seed() {
        ict = subject("ICT");
        dataRep = chapter(ict, "Data Representation", 1);
        networking = chapter(ict, "Networking", 2);
        binary = topic(dataRep, "Binary");
        hex = topic(dataRep, "Hexadecimal");
        dataQuiz = publishedQuiz(dataRep);
        netQuiz = publishedQuiz(networking);

        question(dataQuiz, binary, "Convert 1010 to decimal", QuestionStatus.APPROVED, QuestionDifficulty.EASY, "EN", "Place values");
        question(dataQuiz, binary, "Add binary 1+1", QuestionStatus.PENDING, QuestionDifficulty.MEDIUM, "EN", null);
        question(dataQuiz, hex, "Convert FF to decimal", QuestionStatus.PENDING, QuestionDifficulty.HARD, "SI", "  ");
        question(dataQuiz, hex, "Archived hex question", QuestionStatus.ARCHIVED, QuestionDifficulty.EASY, "EN", "x");
        question(netQuiz, topic(networking, "OSI"), "Which layer routes packets?", QuestionStatus.APPROVED, QuestionDifficulty.MEDIUM, "TA", "Network layer routing");
    }

    private List<String> texts(String query) throws Exception {
        JsonNode page = json(getAs(adminToken, "/api/admin/questions" + query).andExpect(status().isOk()));
        List<String> t = new ArrayList<>();
        page.get("content").forEach(q -> t.add(q.get("questionText").asText()));
        return t;
    }

    @Test
    @DisplayName("Returns the Spring page shape")
    void pageShape() throws Exception {
        JsonNode page = json(getAs(adminToken, "/api/admin/questions?size=2&page=1").andExpect(status().isOk()));

        assertThat(page.get("content")).hasSize(2);
        assertThat(page.get("totalElements").asInt()).isEqualTo(5);
        assertThat(page.get("totalPages").asInt()).isEqualTo(3);
        assertThat(page.get("number").asInt()).isEqualTo(1);
        assertThat(page.get("size").asInt()).isEqualTo(2);
    }

    @Test
    @DisplayName("Filters: status, chapter, subject, topic, difficulty, language")
    void filters() throws Exception {
        assertThat(texts("?status=PENDING")).containsExactlyInAnyOrder("Add binary 1+1", "Convert FF to decimal");
        assertThat(texts("?chapterId=" + networking.getChapterId())).containsExactly("Which layer routes packets?");
        assertThat(texts("?subjectId=" + ict.getSubjectId())).hasSize(5);
        assertThat(texts("?topicId=" + hex.getTopicId())).containsExactlyInAnyOrder("Convert FF to decimal", "Archived hex question");
        assertThat(texts("?difficulty=HARD")).containsExactly("Convert FF to decimal");
        assertThat(texts("?language=TA")).containsExactly("Which layer routes packets?");
        assertThat(texts("?status=APPROVED&chapterId=" + dataRep.getChapterId())).containsExactly("Convert 1010 to decimal");
    }

    @Test
    @DisplayName("missingExplanation=true matches null and blank explanations")
    void missingExplanation() throws Exception {
        assertThat(texts("?missingExplanation=true")).containsExactlyInAnyOrder("Add binary 1+1", "Convert FF to decimal");
        assertThat(texts("?missingExplanation=false")).doesNotContain("Add binary 1+1", "Convert FF to decimal");
    }

    @Test
    @DisplayName("search is case-insensitive over question text and explanation")
    void search() throws Exception {
        assertThat(texts("?search=CONVERT")).containsExactlyInAnyOrder("Convert 1010 to decimal", "Convert FF to decimal");
        assertThat(texts("?search=routing")).containsExactly("Which layer routes packets?");
        assertThat(texts("?search=nothing-matches")).isEmpty();
    }

    @Test
    @DisplayName("Summary fields: chapter/subject names, options, answer stats and open reports")
    void summaryFields() throws Exception {
        Question q = approvedQuestion(dataQuiz, binary, "Stats question");
        completedAttempt(student("S"), dataQuiz, List.of(q), results(1, 4), OffsetDateTime.now());

        JsonNode page = json(getAs(adminToken, "/api/admin/questions?search=Stats question"));
        JsonNode s = page.get("content").get(0);

        assertThat(s.get("chapterId").asLong()).isEqualTo(dataRep.getChapterId());
        assertThat(s.get("chapterName").asText()).isEqualTo("Data Representation");
        assertThat(s.get("subjectName").asText()).isEqualTo("ICT");
        assertThat(s.get("topicName").asText()).isEqualTo("Binary");
        assertThat(s.get("optionsCount").asInt()).isEqualTo(3);
        assertThat(s.get("options")).hasSize(3);
        assertThat(s.get("answerCount").asLong()).isEqualTo(4);
        assertThat(s.get("correctRate").asDouble()).isEqualTo(25.0); // percentage (0-100)
        assertThat(s.get("hasRecordedAnswers").asBoolean()).isTrue();
        assertThat(s.get("openReportCount").asLong()).isZero();
    }

    @Test
    @DisplayName("Quiz list and detail report pendingCount and approvedCount")
    void quizPendingCount() throws Exception {
        JsonNode list = json(getAs(adminToken, "/api/admin/quizzes").andExpect(status().isOk()));
        JsonNode dataSummary = null;
        for (JsonNode q : list.path("content").isMissingNode() ? list : list.get("content")) {
            if (q.get("quizId").asLong() == dataQuiz.getQuizId()) dataSummary = q;
        }
        assertThat(dataSummary).isNotNull();
        assertThat(dataSummary.get("pendingCount").asLong()).isEqualTo(2);
        assertThat(dataSummary.get("approvedCount").asLong()).isEqualTo(1);

        JsonNode detail = json(getAs(adminToken, "/api/admin/quizzes/" + netQuiz.getQuizId()).andExpect(status().isOk()));
        assertThat(detail.get("pendingCount").asLong()).isZero();
        assertThat(detail.get("approvedCount").asLong()).isEqualTo(1);
    }

    @Test
    @DisplayName("Students cannot list admin questions or quizzes")
    void adminOnly() throws Exception {
        String t = token(student("Nosy"));
        getAs(t, "/api/admin/questions").andExpect(status().isForbidden());
        getAs(t, "/api/admin/quizzes").andExpect(status().isForbidden());
    }
}
