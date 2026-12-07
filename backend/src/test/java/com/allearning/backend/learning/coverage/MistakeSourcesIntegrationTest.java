package com.allearning.backend.learning.coverage;

import com.allearning.backend.academic.entity.Chapter;
import com.allearning.backend.academic.entity.Subject;
import com.allearning.backend.auth.User;
import com.allearning.backend.learning.entity.MistakeRecord;
import com.allearning.backend.learning.entity.MistakeStatus;
import com.allearning.backend.learning.entity.Question;
import com.allearning.backend.learning.entity.Quiz;
import com.allearning.backend.learning.event.GradedAnswersEvent;
import com.allearning.backend.learning.event.GradedSourceType;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Row 15: MistakeService#onGradedAnswers records mistakes from all five graded
 * sources (proven end to end through each real submit endpoint), the
 * 3-correct-in-a-row mastery rule (BR-33), streak reset on a wrong answer,
 * and analytics including diagnostic answers.
 */
class MistakeSourcesIntegrationTest extends LearningIntegrationTestSupport {

    @Autowired private ApplicationEventPublisher publisher;
    @Autowired private TransactionTemplate tx;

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
        qs = approvedQuestions(quiz, topic(chapter, "Binary"), 10, "Mistake");
        student = student("Student");
        studentToken = token(student);
    }

    private Set<Long> mistakeQuestionIds() {
        return mistakes.findAll().stream().filter(m -> m.getUserId().equals(student.getUserId()))
                .map(MistakeRecord::getQuestionId).collect(Collectors.toSet());
    }

    /** Answers every question of an assessment wrong. */
    private void submitAssessmentAllWrong(String type, Map<String, Object> scope) throws Exception {
        Map<String, Object> body = new java.util.HashMap<>(scope);
        body.put("assessmentType", type);
        body.put("language", "EN");
        JsonNode a = json(postAs(studentToken, "/api/diagnostic-assessments", body).andExpect(status().isCreated()));
        List<Map<String, Object>> payload = new ArrayList<>();
        a.get("questions").forEach(q -> payload.add(Map.of("questionId", q.get("questionId").asLong(),
                "selectedOptionId", wrongOptionId(q.get("questionId").asLong()))));
        postAs(studentToken, "/api/diagnostic-assessments/" + a.get("assessmentId").asLong() + "/submit", Map.of("answers", payload))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("Chapter quiz: wrong answers become ACTIVE mistakes, right answers do not")
    void chapterQuizSource() throws Exception {
        long attemptId = json(postAs(studentToken, "/api/quizzes/" + quiz.getQuizId() + "/attempts", Map.of("language", "EN"))).get("attemptId").asLong();

        JsonNode result = submitAttempt(studentToken, attemptId, List.of(false, false, true, true, true, true, true, true, true, true));

        long wrong = 0;
        for (JsonNode q : result.get("questions")) if (!q.get("isCorrect").asBoolean()) wrong++;
        assertThat(wrong).isEqualTo(2);
        assertThat(mistakes.findAll()).hasSize(2).allSatisfy(m -> {
            assertThat(m.getStatus()).isEqualTo(MistakeStatus.ACTIVE);
            assertThat(m.getCorrectStreak()).isZero();
        });
    }

    @Test
    @DisplayName("Initial diagnostic: wrong answers become mistakes")
    void diagnosticSource() throws Exception {
        submitAssessmentAllWrong("INITIAL_DIAGNOSTIC", Map.of("scopeType", "CHAPTERS", "chapterIds", List.of(chapter.getChapterId())));

        assertThat(mistakeQuestionIds()).hasSize(2); // assessment-questions-per-chapter
    }

    @Test
    @DisplayName("Overall quiz: wrong answers become mistakes")
    void overallQuizSource() throws Exception {
        submitAssessmentAllWrong("OVERALL_QUIZ", Map.of("scopeType", "ALL_SUBJECTS"));

        assertThat(mistakeQuestionIds()).hasSize(2);
    }

    @Test
    @DisplayName("Study session: wrong answers become mistakes")
    void studySessionSource() throws Exception {
        JsonNode s = json(postAs(studentToken, "/api/me/study-sessions", Map.of("durationMinutes", 10, "subjectId", ict.getSubjectId()))
                .andExpect(status().isCreated()));

        submitAttempt(studentToken, s.get("attemptId").asLong(), List.of(false));

        assertThat(mistakeQuestionIds()).hasSize(s.get("questionCount").asInt());
    }

    @Test
    @DisplayName("Mistake practice: a correct practice answer advances the streak of the existing mistake")
    void mistakePracticeSource() throws Exception {
        MistakeRecord m = new MistakeRecord(student.getUserId(), qs.get(0).getQuestionId());
        m.setStatus(MistakeStatus.ACTIVE);
        m.setCorrectStreak(0);
        m.setLastAnsweredAt(OffsetDateTime.now().minusDays(1));
        mistakes.save(m);
        long attemptId = json(postAs(studentToken, "/api/me/mistakes/practice", Map.of("chapterId", chapter.getChapterId(), "count", 1))
                .andExpect(status().isCreated())).get("attemptId").asLong();

        submitAttempt(studentToken, attemptId, List.of(true));

        assertThat(mistakes.findById(m.getMistakeId()).orElseThrow().getCorrectStreak()).isEqualTo(1);
    }

    @ParameterizedTest
    @EnumSource(GradedSourceType.class)
    @DisplayName("The listener records a wrong answer from every source type")
    void listenerIsSourceAgnostic(GradedSourceType source) {
        publish(source, qs.get(0), false);

        MistakeRecord m = mistakes.findAll().get(0);
        assertThat(m.getQuestionId()).isEqualTo(qs.get(0).getQuestionId());
        assertThat(m.getStatus()).isEqualTo(MistakeStatus.ACTIVE);
    }

    private void publish(GradedSourceType source, Question q, boolean correct) {
        tx.executeWithoutResult(s -> publisher.publishEvent(new GradedAnswersEvent(
                student.getUserId(), source, 1L, null, OffsetDateTime.now(),
                List.of(new GradedAnswersEvent.GradedAnswerItem(q.getQuestionId(), chapter.getChapterId(), q.getTopicId(), correct)))));
    }

    @Test
    @DisplayName("BR-33: three correct answers in a row master a mistake")
    void threeInARowMasters() {
        Question q = qs.get(0);
        publish(GradedSourceType.CHAPTER_QUIZ, q, false);
        publish(GradedSourceType.MISTAKE_PRACTICE, q, true);
        publish(GradedSourceType.STUDY_SESSION, q, true);
        assertThat(mistakes.findAll().get(0).getStatus()).isEqualTo(MistakeStatus.ACTIVE);

        publish(GradedSourceType.OVERALL_QUIZ, q, true);

        MistakeRecord m = mistakes.findAll().get(0);
        assertThat(m.getStatus()).isEqualTo(MistakeStatus.MASTERED);
        assertThat(m.getCorrectStreak()).isEqualTo(3);
        assertThat(m.getMasteredAt()).isNotNull();
    }

    @Test
    @DisplayName("A wrong answer resets the streak, so mastery needs three new correct answers")
    void wrongAnswerResetsStreak() {
        Question q = qs.get(0);
        publish(GradedSourceType.CHAPTER_QUIZ, q, false);
        publish(GradedSourceType.MISTAKE_PRACTICE, q, true);
        publish(GradedSourceType.MISTAKE_PRACTICE, q, true);
        publish(GradedSourceType.MISTAKE_PRACTICE, q, false);
        assertThat(mistakes.findAll().get(0).getCorrectStreak()).isZero();

        publish(GradedSourceType.MISTAKE_PRACTICE, q, true);
        publish(GradedSourceType.MISTAKE_PRACTICE, q, true);
        assertThat(mistakes.findAll().get(0).getStatus()).isEqualTo(MistakeStatus.ACTIVE);
        publish(GradedSourceType.MISTAKE_PRACTICE, q, true);
        assertThat(mistakes.findAll().get(0).getStatus()).isEqualTo(MistakeStatus.MASTERED);
    }

    @Test
    @DisplayName("A mastered question answered wrong becomes ACTIVE again")
    void masteredMistakeReactivates() {
        Question q = qs.get(0);
        publish(GradedSourceType.CHAPTER_QUIZ, q, false);
        for (int i = 0; i < 3; i++) publish(GradedSourceType.MISTAKE_PRACTICE, q, true);

        publish(GradedSourceType.INITIAL_DIAGNOSTIC, q, false);

        MistakeRecord m = mistakes.findAll().get(0);
        assertThat(m.getStatus()).isEqualTo(MistakeStatus.ACTIVE);
        assertThat(m.getCorrectStreak()).isZero();
        assertThat(m.getMasteredAt()).isNull();
    }

    @Test
    @DisplayName("A correct answer with no prior mistake creates nothing")
    void correctFirstAnswerCreatesNoMistake() {
        publish(GradedSourceType.CHAPTER_QUIZ, qs.get(0), true);

        assertThat(mistakes.count()).isZero();
    }

    @Test
    @DisplayName("Student analytics include diagnostic answers")
    void analyticsIncludeDiagnosticAnswers() throws Exception {
        completedDiagnostic(student, qs, results(1, 6), OffsetDateTime.now());

        JsonNode list = json(getAs(studentToken, "/api/me/analytics/chapters").andExpect(status().isOk()));
        JsonNode row = list.isArray() ? list.get(0) : list.get("chapters").get(0);

        assertThat(row.get("answerCount").asInt()).isEqualTo(6);
        assertThat(row.get("level").asText()).isEqualTo("WEAK");
    }
}
